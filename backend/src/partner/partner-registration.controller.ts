import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Headers,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Req,
  Res,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { Throttle } from '@nestjs/throttler';
import {
  ApiBearerAuth,
  ApiBody,
  ApiConsumes,
  ApiHeader,
  ApiOperation,
  ApiTags,
} from '@nestjs/swagger';
import type { Request, Response } from 'express';
import { createReadStream } from 'node:fs';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { AdminOrSuperAdminGuard } from '../admin/admin-or-super-admin.guard';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import { PartnerRegistrationService } from './partner-registration.service';
import { PartnerRegistrationSessionService } from './partner-registration-session.service';
import { SubmitPartnerRegistrationDto } from './dto/submit-partner-registration.dto';
import {
  CreatePartnerRegistrationSessionDto,
  VerifyPartnerRegistrationSessionOtpDto,
} from './dto/create-partner-registration-session.dto';
import { MediaService } from '../media/media.service';

@ApiTags('partner-registration')
@Controller('v1/partner-registrations')
export class PartnerRegistrationController {
  constructor(
    private readonly partner: PartnerRegistrationService,
    private readonly media: MediaService,
    private readonly regSessions: PartnerRegistrationSessionService,
  ) {}

  private clientBind(req: Request): string | null {
    return PartnerRegistrationSessionService.clientBindFromIp(req.ip);
  }

  @Post('session')
  @HttpCode(HttpStatus.CREATED)
  @Throttle({ default: { limit: 5, ttl: 60_000 } })
  @ApiOperation({
    summary:
      'Create a short-lived registration session with email OTP (required before submit/proof).',
  })
  createSession(
    @Body() dto: CreatePartnerRegistrationSessionDto,
    @Req() req: Request,
  ) {
    return this.regSessions.createSession(dto.email, {
      clientBind: this.clientBind(req),
    });
  }

  @Post('session/verify-otp')
  @HttpCode(HttpStatus.OK)
  @Throttle({ default: { limit: 8, ttl: 60_000 } })
  @ApiOperation({
    summary: 'Verify email OTP for a registration session (required before proof upload)',
  })
  verifySessionOtp(
    @Body() dto: VerifyPartnerRegistrationSessionOtpDto,
    @Req() req: Request,
  ) {
    return this.regSessions.verifySessionOtp(dto.sessionToken, dto.code, {
      clientBind: this.clientBind(req),
    });
  }

  @Post()
  @HttpCode(HttpStatus.CREATED)
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @ApiOperation({
    summary:
      'Публичная заявка на дайв-центр или магазин (ожидает верификации супер-админом)',
  })
  submit(@Body() dto: SubmitPartnerRegistrationDto, @Req() req: Request) {
    return this.partner.submit(dto, { clientBind: this.clientBind(req) });
  }

  @Post('proof')
  @HttpCode(HttpStatus.CREATED)
  @Throttle({ default: { limit: 3, ttl: 60_000 } })
  @ApiOperation({
    summary:
      'Публичная загрузка документа для подтверждения владения (email OTP + X-Registration-Session; хранится приватно)',
  })
  @ApiHeader({
    name: 'X-Registration-Session',
    required: true,
    description:
      'Token from POST /v1/partner-registrations/session (email OTP must be verified)',
  })
  @ApiConsumes('multipart/form-data')
  @ApiBody({
    schema: {
      type: 'object',
      properties: { file: { type: 'string', format: 'binary' } },
    },
  })
  @UseInterceptors(
    FileInterceptor('file', {
      storage: createTempDiskStorage('divehub-partner-proofs'),
      limits: { fileSize: 5 * 1024 * 1024 },
    }),
  )
  async uploadProof(
    @UploadedFile() file: Express.Multer.File | undefined,
    @Headers('x-registration-session') sessionHeader: string | undefined,
    @Req() req: Request,
  ) {
    if (!file) {
      throw new BadRequestException('file required (field: file)');
    }
    const bind = { clientBind: this.clientBind(req) };
    // Reject before writing to private storage if session/OTP is missing/invalid.
    await this.regSessions.assertEmailVerifiedForProof(sessionHeader, bind);
    try {
      if (!file.path && !file.buffer?.length) {
        throw new BadRequestException('file required (field: file)');
      }
      const saved = await this.media.savePrivatePartnerProofFromUpload(file);
      await this.regSessions.bindProofToSession(
        sessionHeader,
        saved.filename,
        bind,
      );
      return saved;
    } finally {
      await unlinkQuiet(file.path);
    }
  }

  @Get('proofs/:name')
  @UseGuards(JwtAuthGuard, AdminOrSuperAdminGuard)
  @ApiBearerAuth()
  @ApiOperation({
    summary:
      'Admin-only read of a private partner ownership proof (not world-readable)',
  })
  async getProof(@Param('name') name: string, @Res() res: Response) {
    const { filePath, mime, size } =
      await this.media.getPrivatePartnerProofInfo(name);
    res.status(200);
    res.set({
      'Content-Length': String(size),
      'Content-Type': mime,
      'Content-Disposition': 'inline',
      'X-Content-Type-Options': 'nosniff',
      'Cache-Control': 'private, no-store',
    });
    createReadStream(filePath).pipe(res);
  }
}
