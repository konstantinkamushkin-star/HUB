import {
  Controller,
  Get,
  Post,
  UseGuards,
  UseInterceptors,
  UploadedFile,
  BadRequestException,
  Body,
  ServiceUnavailableException,
  StreamableFile,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth } from '@nestjs/swagger';
import { stat } from 'fs/promises';
import { UnderwaterAiService, ProcessUnderwaterOptions } from './underwater-ai.service';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { Public } from '../auth/decorators/public.decorator';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import {
  assertImageMagicBytes,
  readUploadHead,
} from '../media/media-magic.util';

@Controller('v1/underwater-ai')
export class UnderwaterAiController {
  constructor(private readonly underwaterAi: UnderwaterAiService) {}

  @Get('ping')
  @Public()
  ping(): { ok: boolean } {
    return { ok: true };
  }

  @Post('health')
  @Public()
  async health(): Promise<{ available: boolean }> {
    return { available: this.underwaterAi.isAvailable() };
  }

  @Post('process')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @UseInterceptors(
    FileInterceptor('image', {
      storage: createTempDiskStorage('divehub-underwater-ai'),
      limits: { fileSize: 25 * 1024 * 1024 },
    }),
  )
  async process(
    @UploadedFile() file: Express.Multer.File | undefined,
    @Body('depth_m') depthMeters?: string,
    @Body('strength') strength?: string,
    @Body('use_ai') useAi?: string,
    @Body('pipeline') pipeline?: string,
    @Body('gpt_preserve_blues') gptPreserveBlues?: string,
    @Body('gpt_detail_boost') gptDetailBoost?: string,
    @Body('gpt_warmth_bias') gptWarmthBias?: string,
    @Body('gpt_dehaze_strength') gptDehazeStrength?: string,
    @Body('gpt_red_recovery_strength') gptRedRecoveryStrength?: string,
    @Body('gpt_noise_reduction') gptNoiseReduction?: string,
  ): Promise<StreamableFile> {
    if (!file || (!file.path && !file.buffer?.length)) {
      throw new BadRequestException('Image file is required (field: image)');
    }
    if (!this.underwaterAi.isAvailable()) {
      throw new ServiceUnavailableException(
        'AI underwater service is not configured. Set AI_UNDERWATER_SERVICE_URL in backend.',
      );
    }

    const head = await readUploadHead(file);
    const sniffedExt = assertImageMagicBytes(head);
    const contentType =
      sniffedExt === '.png'
        ? 'image/png'
        : sniffedExt === '.webp'
          ? 'image/webp'
          : 'image/jpeg';

    const plRaw = (pipeline || 'default').trim();
    const pl = plRaw.toLowerCase() || 'default';
    const optFloat = (s: string | undefined): number | undefined => {
      if (s == null || String(s).trim() === '') return undefined;
      const x = parseFloat(String(s));
      return Number.isFinite(x) ? x : undefined;
    };
    const options: ProcessUnderwaterOptions = {
      depthMeters: depthMeters != null ? parseFloat(depthMeters) : 10,
      strength: strength != null ? parseFloat(strength) : 0.7,
      useAi: pl === 'default' ? useAi !== 'false' : false,
      pipeline: plRaw || 'default',
      gptPreserveBlues: optFloat(gptPreserveBlues),
      gptDetailBoost: optFloat(gptDetailBoost),
      gptWarmthBias: optFloat(gptWarmthBias),
      gptDehazeStrength: optFloat(gptDehazeStrength),
      gptRedRecoveryStrength: optFloat(gptRedRecoveryStrength),
      gptNoiseReduction: optFloat(gptNoiseReduction),
    };

    try {
      // Prefer disk path → stream into FormData (avoid full readFile into RAM).
      let source: Buffer | { path: string; size: number; contentType: string };
      if (file.path) {
        const st = await stat(file.path);
        if (!st.isFile() || st.size <= 0) {
          throw new BadRequestException('Image file is required (field: image)');
        }
        source = {
          path: file.path,
          size: st.size,
          contentType,
        };
      } else {
        source = Buffer.from(file.buffer);
        if (!source.length) {
          throw new BadRequestException('Image file is required (field: image)');
        }
      }
      const result = await this.underwaterAi.processImage(source, options);
      return new StreamableFile(result, { type: 'image/jpeg' });
    } finally {
      await unlinkQuiet(file.path);
    }
  }
}
