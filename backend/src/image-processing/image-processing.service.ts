import {
  Injectable,
  Logger,
  NotFoundException,
  BadRequestException,
  ForbiddenException,
  Inject,
} from '@nestjs/common';
import { CACHE_MANAGER } from '@nestjs/cache-manager';
import { ConfigService } from '@nestjs/config';
import type { Cache } from 'cache-manager';
import * as fs from 'fs/promises';
import * as path from 'path';
import { randomUUID } from 'crypto';
import { UnderwaterAiService, type ProcessUnderwaterOptions } from '../underwater-ai/underwater-ai.service';
import { MediaService } from '../media/media.service';
import { ProcessImageDto } from './dto/process-image.dto';
import {
  assertImageMagicBytes,
  readUploadHead,
} from '../media/media-magic.util';

/**
 * Image-processing job/upload metadata is stored in the Nest cache (Redis in
 * production, in-memory in local dev). That keeps status lookups durable across
 * process restarts and multi-pod routing.
 *
 * Intermediate upload pixels live under `IMAGE_PROCESSING_WORK_DIR` (default:
 * `<cwd>/uploads/image-processing`, i.e. the same volume as media in Docker).
 * Finished results are written via `MediaService` into `uploads/media` with
 * opaque UUID filenames and served through `/api/media/files/...` (and still
 * via authenticated `GET /api/v1/image/result/:jobId` for API compatibility).
 *
 * Multi-pod: mount a shared volume on `uploads/` (or set WORK_DIR onto that
 * volume). Object storage (S3) is not wired yet — shared disk is the baseline.
 */

type JobStatus = 'queued' | 'processing' | 'done' | 'failed';

interface UploadRecord {
  path: string;
  expiresAt: number;
  ownerUserId: string;
}

interface JobRecord {
  id: string;
  imageId: string;
  ownerUserId: string;
  status: JobStatus;
  progress: number;
  error?: string;
  /** Absolute path under uploads/media (shared volume). */
  resultPath?: string;
  /** Public media URL (`/api/media/files/<uuid>.jpg`). */
  resultUrl?: string;
  createdAt: number;
}

const JOB_TTL_MS = 3_600_000;
const UPLOAD_PREFIX = 'imgproc:upload:';
const JOB_PREFIX = 'imgproc:job:';

@Injectable()
export class ImageProcessingService {
  private readonly logger = new Logger(ImageProcessingService.name);
  private readonly workDir: string;

  constructor(
    private readonly underwaterAi: UnderwaterAiService,
    private readonly media: MediaService,
    @Inject(CACHE_MANAGER) private readonly cache: Cache,
    private readonly configService: ConfigService,
  ) {
    const configured = this.configService.get<string>('IMAGE_PROCESSING_WORK_DIR');
    this.workDir =
      configured?.trim() ||
      path.join(process.cwd(), 'uploads', 'image-processing');
    void this.ensureWorkDir();
    const sweep = setInterval(() => this.sweepExpiredFiles(), 60_000);
    if (typeof (sweep as any).unref === 'function') (sweep as any).unref();
  }

  private async ensureWorkDir() {
    await fs.mkdir(this.workDir, { recursive: true });
  }

  private uploadKey(id: string) {
    return `${UPLOAD_PREFIX}${id}`;
  }

  private jobKey(id: string) {
    return `${JOB_PREFIX}${id}`;
  }

  private remainingTtlMs(createdOrExpiresAt: number, isAbsoluteExpiry: boolean): number {
    const expiresAt = isAbsoluteExpiry
      ? createdOrExpiresAt
      : createdOrExpiresAt + JOB_TTL_MS;
    return Math.max(1_000, expiresAt - Date.now());
  }

  private async putUpload(id: string, rec: UploadRecord): Promise<void> {
    await this.cache.set(
      this.uploadKey(id),
      rec,
      this.remainingTtlMs(rec.expiresAt, true),
    );
  }

  private async getUpload(id: string): Promise<UploadRecord | undefined> {
    const rec = await this.cache.get<UploadRecord>(this.uploadKey(id));
    if (!rec) return undefined;
    if (rec.expiresAt < Date.now()) {
      await this.cache.del(this.uploadKey(id));
      return undefined;
    }
    return rec;
  }

  private async putJob(rec: JobRecord): Promise<void> {
    await this.cache.set(
      this.jobKey(rec.id),
      rec,
      this.remainingTtlMs(rec.createdAt, false),
    );
  }

  private async getJob(id: string): Promise<JobRecord | undefined> {
    const rec = await this.cache.get<JobRecord>(this.jobKey(id));
    if (!rec) return undefined;
    if (Date.now() - rec.createdAt > JOB_TTL_MS) {
      await this.cache.del(this.jobKey(id));
      return undefined;
    }
    return rec;
  }

  /** Best-effort unlink of aged intermediate uploads; results live in media. */
  private sweepExpiredFiles() {
    void (async () => {
      try {
        const entries = await fs.readdir(this.workDir);
        const now = Date.now();
        for (const name of entries) {
          const fp = path.join(this.workDir, name);
          try {
            const st = await fs.stat(fp);
            if (now - st.mtimeMs > JOB_TTL_MS) {
              await fs.unlink(fp).catch(() => {});
            }
          } catch {
            // ignore per-file races
          }
        }
      } catch {
        // work dir missing — ignore
      }
    })();
  }

  async saveUpload(
    userId: string,
    buffer: Buffer,
    originalName: string,
  ): Promise<{ image_id: string }>;
  async saveUpload(
    userId: string,
    source: { buffer?: Buffer; path?: string },
    originalName: string,
  ): Promise<{ image_id: string }>;
  async saveUpload(
    userId: string,
    bufferOrSource: Buffer | { buffer?: Buffer; path?: string },
    originalName: string,
  ): Promise<{ image_id: string }> {
    await this.ensureWorkDir();
    const id = randomUUID();
    const source =
      Buffer.isBuffer(bufferOrSource)
        ? { buffer: bufferOrSource }
        : bufferOrSource;
    const head = await readUploadHead(source);
    const sniffedExt = assertImageMagicBytes(head);
    const ext = sniffedExt;
    const fp = path.join(this.workDir, `up_${id}${ext}`);
    if (source.path) {
      try {
        await fs.rename(source.path, fp);
      } catch {
        await fs.copyFile(source.path, fp);
        try {
          await fs.unlink(source.path);
        } catch {
          // ignore
        }
      }
    } else if (source.buffer?.length) {
      await fs.writeFile(fp, source.buffer);
    } else {
      throw new BadRequestException('Image file is required (field: image)');
    }
    const expiresAt = Date.now() + JOB_TTL_MS;
    await this.putUpload(id, { path: fp, expiresAt, ownerUserId: userId });
    return { image_id: id };
  }

  async createJob(
    userId: string,
    dto: ProcessImageDto,
  ): Promise<{ job_id: string; status: JobStatus }> {
    const upload = await this.getUpload(dto.image_id);
    if (!upload) {
      throw new BadRequestException('Unknown or expired image_id. Upload again.');
    }
    if (upload.ownerUserId !== userId) {
      throw new ForbiddenException('Not allowed to process this upload');
    }
    const jobId = randomUUID();
    const rec: JobRecord = {
      id: jobId,
      imageId: dto.image_id,
      ownerUserId: userId,
      status: 'queued',
      progress: 0,
      createdAt: Date.now(),
    };
    await this.putJob(rec);
    setImmediate(() => this.runJob(jobId, dto).catch((e) => this.logger.error(e)));
    return { job_id: jobId, status: 'queued' };
  }

  async getStatus(
    userId: string,
    jobId: string,
  ): Promise<{
    job_id: string;
    status: JobStatus;
    progress: number;
    error?: string;
    result_url?: string;
  }> {
    const j = await this.requireOwnedJob(userId, jobId);
    const row: {
      job_id: string;
      status: JobStatus;
      progress: number;
      error?: string;
      result_url?: string;
    } = {
      job_id: j.id,
      status: j.status,
      progress: j.progress,
    };
    if (j.status === 'failed' && j.error) row.error = j.error;
    if (j.status === 'done' && j.resultUrl) row.result_url = j.resultUrl;
    return row;
  }

  async getResultPath(userId: string, jobId: string): Promise<string> {
    const j = await this.requireOwnedJob(userId, jobId);
    if (j.status !== 'done' || !j.resultPath) {
      throw new BadRequestException(`Job not ready: ${j.status}`);
    }
    try {
      await fs.access(j.resultPath);
    } catch {
      throw new NotFoundException(
        'Result file missing. Ensure uploads/ is on a shared volume across pods (IMAGE_PROCESSING_WORK_DIR + uploads/media).',
      );
    }
    return j.resultPath;
  }

  /** Public media URL when the job finished via MediaService. */
  async getResultUrl(userId: string, jobId: string): Promise<string | undefined> {
    const j = await this.requireOwnedJob(userId, jobId);
    return j.resultUrl;
  }

  private async requireOwnedJob(userId: string, jobId: string): Promise<JobRecord> {
    const j = await this.getJob(jobId);
    if (!j) throw new NotFoundException('job_id not found');
    if (j.ownerUserId !== userId) {
      throw new ForbiddenException('Not allowed to access this job');
    }
    return j;
  }

  private async failJob(job: JobRecord, error: string): Promise<void> {
    job.status = 'failed';
    job.progress = 0;
    job.error = error;
    await this.putJob(job);
  }

  private async runJob(jobId: string, dto: ProcessImageDto) {
    const job = await this.getJob(jobId);
    if (!job) {
      this.logger.warn(`Job ${jobId} missing from cache before run`);
      return;
    }
    const upload = await this.getUpload(dto.image_id);
    if (!upload) {
      await this.failJob(job, 'Upload expired or missing before processing started');
      return;
    }

    job.status = 'processing';
    job.progress = 10;
    await this.putJob(job);

    try {
      const buf = await fs.readFile(upload.path);
      job.progress = 40;
      await this.putJob(job);

      if (!this.underwaterAi.isAvailable()) {
        await this.failJob(job, 'Cloud AI is not configured (AI_UNDERWATER_SERVICE_URL).');
        return;
      }

      const p = dto.params;
      const depthMeters = Math.max(0, Math.min(60, (p.depth / 100) * 40));
      const strengthRaw = (p.strength + p.dehaze + p.clarity) / 300;
      const strength = Math.max(0.25, Math.min(1, strengthRaw + Math.abs(p.temperature) / 500));
      const rawPipeline = dto.pipeline ?? p.pipeline;
      const pipeline = (rawPipeline || 'default').trim().toLowerCase();
      const useAi = pipeline === 'default' && p.auto_ai !== false;

      const isGpt = pipeline === 'gpt';
      /** Только явные поля API; иначе Python использует дефолты GptRestoreParams (стабильный GPT). */
      const gptOpts: Partial<
        Pick<
          ProcessUnderwaterOptions,
          | 'gptPreserveBlues'
          | 'gptDetailBoost'
          | 'gptWarmthBias'
          | 'gptDehazeStrength'
          | 'gptRedRecoveryStrength'
          | 'gptNoiseReduction'
        >
      > = {};
      if (isGpt) {
        if (p.gpt_preserve_blues != null) gptOpts.gptPreserveBlues = p.gpt_preserve_blues;
        if (p.gpt_detail_boost != null) gptOpts.gptDetailBoost = p.gpt_detail_boost;
        if (p.gpt_warmth_bias != null) gptOpts.gptWarmthBias = p.gpt_warmth_bias;
        if (p.gpt_dehaze_strength != null) gptOpts.gptDehazeStrength = p.gpt_dehaze_strength;
        if (p.gpt_red_recovery_strength != null)
          gptOpts.gptRedRecoveryStrength = p.gpt_red_recovery_strength;
        if (p.gpt_noise_reduction != null) gptOpts.gptNoiseReduction = p.gpt_noise_reduction;
      }

      const out = await this.underwaterAi.processImage(buf, {
        depthMeters,
        strength,
        useAi,
        pipeline: pipeline || 'default',
        ...gptOpts,
      });

      job.progress = 90;
      await this.putJob(job);

      const saved = await this.media.saveProcessedImage(out);
      job.resultPath = saved.filePath;
      job.resultUrl = saved.url;
      job.status = 'done';
      job.progress = 100;
      await this.putJob(job);

      // Drop intermediate upload bytes; result lives under uploads/media.
      await fs.unlink(upload.path).catch(() => {});
    } catch (e: any) {
      this.logger.warn(`Job ${jobId} failed: ${e?.message}`);
      await this.failJob(job, e?.message || 'processing_failed');
    }
  }
}
