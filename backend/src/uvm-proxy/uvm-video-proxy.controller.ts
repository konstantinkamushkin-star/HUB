import {
  BadGatewayException,
  BadRequestException,
  Controller,
  Param,
  Post,
  Query,
  Res,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth } from '@nestjs/swagger';
import axios, { AxiosError } from 'axios';
import FormData from 'form-data';
import type { Response } from 'express';
import { createReadStream, createWriteStream } from 'node:fs';
import { mkdtemp, rm, stat } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { pipeline } from 'node:stream/promises';
import { MediaBrandingService } from '../branding/media-branding.service';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import {
  assertUploadMagicBytes,
  readUploadHead,
} from '../media/media-magic.util';
import { assertAllowedUvmEngine } from './uvm-engine.util';
import { resolveUvmBaseUrl } from './uvm-url.util';

/** Align with multer upload cap + headroom for encoded response. */
const UVM_VIDEO_MAX_CONTENT_BYTES = 750 * 1024 * 1024;

@Controller('v1/process/video')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class UvmVideoProxyController {
  constructor(private readonly branding: MediaBrandingService) {}

  @Post(':engine')
  @UseInterceptors(
    FileInterceptor('video', {
      storage: createTempDiskStorage('divehub-uvm-video'),
      limits: { fileSize: 500 * 1024 * 1024 },
    }),
  )
  async forward(
    @Param('engine') engine: string,
    @UploadedFile() file: Express.Multer.File | undefined,
    @Query('max_side') maxSide: string | undefined,
    @Query('video_mode') videoMode: string | undefined,
    @Query('sample_frames') sampleFrames: string | undefined,
    @Res() res: Response,
  ) {
    if (!file || (!file.path && !file.buffer?.length)) {
      throw new BadRequestException('multipart field "video" is required');
    }

    const head = await readUploadHead(file);
    const claimedExt = (() => {
      const name = (file.originalname || '').toLowerCase();
      if (name.endsWith('.mov')) return '.mov';
      if (name.endsWith('.m4a')) return '.m4a';
      return '.mp4';
    })();
    assertUploadMagicBytes(head, claimedExt);

    const uvm = resolveUvmBaseUrl();
    const eng = assertAllowedUvmEngine(engine);
    const qs = new URLSearchParams();
    if (maxSide != null && maxSide !== '') qs.set('max_side', maxSide);
    if (videoMode != null && videoMode !== '') qs.set('video_mode', videoMode);
    if (sampleFrames != null && sampleFrames !== '') {
      qs.set('sample_frames', sampleFrames);
    }
    const q = qs.toString();
    const url = `${uvm}/v1/process/video/${eng}${q ? `?${q}` : ''}`;

    const fd = new FormData();
    const filename = file.originalname?.trim() || `video${claimedExt}`;
    const contentType =
      claimedExt === '.mov'
        ? 'video/quicktime'
        : claimedExt === '.m4a'
          ? 'audio/mp4'
          : 'video/mp4';

    const timeoutMs = (() => {
      const raw = process.env.UVM_VIDEO_PROXY_TIMEOUT_MS?.trim();
      if (raw) {
        const n = parseInt(raw, 10);
        if (Number.isFinite(n) && n >= 120_000) return n;
      }
      // 5+ min source video can exceed 10 min wall time (upload + CPU + download).
      return 3_600_000;
    })();

    let downloadDir: string | undefined;
    let downloadPath: string | undefined;
    let brandedPath: string | undefined;
    try {
      if (file.path) {
        const st = await stat(file.path);
        fd.append('video', createReadStream(file.path), {
          filename,
          contentType,
          knownLength: st.size,
        });
      } else {
        fd.append('video', file.buffer, {
          filename,
          contentType,
        });
      }

      const r = await axios.post(url, fd, {
        headers: fd.getHeaders(),
        timeout: timeoutMs,
        maxBodyLength: UVM_VIDEO_MAX_CONTENT_BYTES,
        maxContentLength: UVM_VIDEO_MAX_CONTENT_BYTES,
        responseType: 'stream',
        validateStatus: () => true,
      });
      res.status(r.status);

      if (r.status >= 200 && r.status < 300) {
        downloadDir = await mkdtemp(join(tmpdir(), 'divehub-uvm-video-out-'));
        downloadPath = join(downloadDir, 'raw.mp4');
        await pipeline(r.data, createWriteStream(downloadPath));
        brandedPath =
          (await this.branding.watermarkMp4File(downloadPath)) ?? undefined;
        const servePath = brandedPath || downloadPath;
        const st = await stat(servePath);
        res.setHeader(
          'Content-Type',
          r.headers['content-type'] || 'video/mp4',
        );
        res.setHeader('Content-Length', String(st.size));
        return await new Promise<void>((resolve, reject) => {
          const stream = createReadStream(servePath);
          stream.on('error', reject);
          res.on('finish', () => resolve());
          res.on('close', () => resolve());
          stream.pipe(res);
        });
      }

      if (r.status === 503) {
        const retry = r.headers['retry-after'];
        if (retry) res.setHeader('Retry-After', String(retry));
      }
      // Error body: stream a small amount into a string (cap 64KiB).
      const chunks: Buffer[] = [];
      let total = 0;
      await new Promise<void>((resolve, reject) => {
        r.data.on('data', (c: Buffer) => {
          if (total < 65_536) {
            chunks.push(c);
            total += c.length;
          }
        });
        r.data.on('end', () => resolve());
        r.data.on('error', reject);
      });
      return res.send(Buffer.concat(chunks).toString('utf-8'));
    } catch (e) {
      const err = e as AxiosError;
      if (err.code === 'ECONNREFUSED' || err.code === 'ENOTFOUND') {
        throw new BadGatewayException(
          `Cannot reach UVM at ${uvm} (set UVM_URL env if Python service runs elsewhere)`,
        );
      }
      throw new BadGatewayException(
        err.message || 'UVM video proxy request failed',
      );
    } finally {
      await unlinkQuiet(file.path);
      if (downloadDir) {
        await rm(downloadDir, { recursive: true, force: true }).catch(
          () => undefined,
        );
      }
      if (brandedPath) {
        await rm(dirname(brandedPath), { recursive: true, force: true }).catch(
          () => undefined,
        );
      }
    }
  }
}
