import {
  BadRequestException,
  Body,
  Controller,
  Headers,
  HttpCode,
  HttpStatus,
  Post,
} from '@nestjs/common';
import { ApiOperation, ApiTags } from '@nestjs/swagger';
import { Throttle } from '@nestjs/throttler';
import { JwtService } from '@nestjs/jwt';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { Public } from '../auth/decorators/public.decorator';
import { isAccessJwtPayload } from '../auth/access-jwt-payload.util';
import { AccessTokenRevokeService } from '../auth/access-token-revoke.service';
import { AnalyticsEventEntity } from '../admin/entities/analytics-event.entity';
import { IngestAnalyticsEventDto } from './dto/ingest-analytics-event.dto';
import { sanitizeAnalyticsProperties } from './sanitize-analytics-properties';
import { isServerOnlyAnalyticsEvent } from './analytics.constants';

@ApiTags('analytics')
@Controller('analytics')
export class AnalyticsIngestController {
  constructor(
    @InjectRepository(AnalyticsEventEntity)
    private readonly eventsRepo: Repository<AnalyticsEventEntity>,
    private readonly jwtService: JwtService,
    private readonly accessRevoke: AccessTokenRevokeService,
  ) {}

  @Post('events')
  @Public()
  @HttpCode(HttpStatus.CREATED)
  @Throttle({ default: { limit: 30, ttl: 60_000 } })
  @ApiOperation({
    summary: 'Ingest a product analytics event',
    description:
      'userId is taken from a valid, non-revoked access JWT when Authorization is present; ' +
      'client-supplied userId is ignored (public ingest stays anonymous otherwise). ' +
      'properties are capped (key count/size) server-side.',
  })
  async ingest(
    @Body() dto: IngestAnalyticsEventDto,
    @Headers('authorization') authorization?: string,
  ) {
    const name = String(dto.name ?? '').trim();
    if (!name) {
      throw new BadRequestException('name is required');
    }
    if (isServerOnlyAnalyticsEvent(name)) {
      throw new BadRequestException(
        'This analytics event name is reserved for server emission',
      );
    }
    const row = this.eventsRepo.create({
      name,
      properties: sanitizeAnalyticsProperties(dto.properties),
      // Never trust dto.userId — spoofing vector on a public route.
      userId: await this.resolveUserIdFromAuth(authorization),
      sessionId: dto.sessionId ?? null,
      source: dto.source ?? null,
    });
    const saved = await this.eventsRepo.save(row);
    return { id: saved.id };
  }

  /**
   * Best-effort: valid non-revoked access JWT → sub; otherwise null.
   * Logged-out / denylisted access tokens must not keep attributing events.
   */
  private async resolveUserIdFromAuth(
    authorization?: string,
  ): Promise<string | null> {
    const raw = authorization?.trim();
    if (!raw) return null;
    const m = /^Bearer\s+(.+)$/i.exec(raw);
    const token = m?.[1]?.trim();
    if (!token) return null;
    try {
      const payload = this.jwtService.verify<{
        sub?: string;
        typ?: string;
        purpose?: string;
        jti?: string;
        iat?: number;
      }>(token);
      if (!isAccessJwtPayload(payload)) return null;
      if (
        await this.accessRevoke.isAccessRevoked({
          userId: payload.sub,
          jti: payload.jti,
          iat: typeof payload.iat === 'number' ? payload.iat : undefined,
        })
      ) {
        return null;
      }
      return payload.sub;
    } catch {
      return null;
    }
  }
}
