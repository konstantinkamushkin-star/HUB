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
import { createReadStream } from 'node:fs';
import { stat } from 'node:fs/promises';
import { MediaBrandingService } from '../branding/media-branding.service';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import { assertAllowedUvmEngine } from './uvm-engine.util';
import { resolveUvmBaseUrl } from './uvm-url.util';
import {
  assertImageMagicBytes,
  readUploadHead,
} from '../media/media-magic.util';

/**
 * Проксирует Python UVM: POST multipart `image` + query `strength` (как в App Store / DiveHub iOS).
 * After a successful enhance, burns DiveHub branding into the JPEG before returning.
 */
@Controller('v1/process/photo')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class UvmProxyController {
  constructor(private readonly branding: MediaBrandingService) {}

  @Post(':engine')
  @UseInterceptors(
    FileInterceptor('image', {
      storage: createTempDiskStorage('divehub-uvm-photo'),
      limits: { fileSize: 40 * 1024 * 1024 },
    }),
  )
  async forward(
    @Param('engine') engine: string,
    @UploadedFile() file: Express.Multer.File | undefined,
    @Query('strength') strength: string | undefined,
    @Query('depth_hint_m') depthHintM: string | undefined,
    @Query('mode') mode: string | undefined,
    @Res({ passthrough: true }) res: Response,
  ) {
    if (!file || (!file.path && !file.buffer?.length)) {
      throw new BadRequestException('multipart field "image" is required');
    }

    const head = await readUploadHead(file);
    const sniffedExt = assertImageMagicBytes(head);

    const uvm = resolveUvmBaseUrl();
    const eng = assertAllowedUvmEngine(engine);
    const params = new URLSearchParams();
    if (strength != null && strength !== '') {
      params.set('strength', strength);
    }
    if (depthHintM != null && depthHintM !== '') {
      params.set('depth_hint_m', depthHintM);
    }
    if (mode != null && mode.trim() !== '') {
      params.set('mode', mode.trim());
    }
    const qs = params.toString();
    const url = `${uvm}/v1/process/photo/${eng}${qs ? `?${qs}` : ''}`;

    const fd = new FormData();
    const filename = file.originalname?.trim() || `photo${sniffedExt}`;
    const contentType =
      sniffedExt === '.png'
        ? 'image/png'
        : sniffedExt === '.webp'
          ? 'image/webp'
          : 'image/jpeg';
    try {
      if (file.path) {
        const st = await stat(file.path);
        fd.append('image', createReadStream(file.path), {
          filename,
          contentType,
          knownLength: st.size,
        });
      } else {
        fd.append('image', file.buffer, {
          filename,
          contentType,
        });
      }

      const r = await axios.post(url, fd, {
        headers: fd.getHeaders(),
        timeout: 180_000,
        // Photo responses are JSON + hex JPEG; keep finite (multer upload ≤40MB).
        maxBodyLength: 50 * 1024 * 1024,
        maxContentLength: 50 * 1024 * 1024,
        validateStatus: () => true,
      });
      res.status(r.status);
      if (r.status >= 200 && r.status < 300 && r.data && typeof r.data === 'object') {
        const body = r.data as { image_jpeg_base64?: string; report?: unknown };
        if (
          typeof body.image_jpeg_base64 === 'string' &&
          body.image_jpeg_base64.length > 0
        ) {
          body.image_jpeg_base64 = await this.branding.watermarkJpegHex(
            body.image_jpeg_base64,
          );
        }
        return body;
      }
      return r.data;
    } catch (e) {
      const err = e as AxiosError;
      if (err.code === 'ECONNREFUSED' || err.code === 'ENOTFOUND') {
        throw new BadGatewayException(
          `Cannot reach UVM at ${uvm} (set UVM_URL env if Python service runs elsewhere)`,
        );
      }
      throw new BadGatewayException(err.message || 'UVM proxy request failed');
    } finally {
      await unlinkQuiet(file.path);
    }
  }
}
