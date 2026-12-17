import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Param,
  Post,
  Query,
  Req,
  Res,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { Throttle } from '@nestjs/throttler';
import { FileInterceptor } from '@nestjs/platform-express';
import {
  ApiBearerAuth,
  ApiBody,
  ApiConsumes,
  ApiOperation,
  ApiTags,
} from '@nestjs/swagger';
import type { Request, Response } from 'express';
import { createReadStream } from 'node:fs';
import { isAccessJwtPayload } from '../auth/access-jwt-payload.util';
import { AccessTokenRevokeService } from '../auth/access-token-revoke.service';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import { MediaService, type MediaVisibility } from './media.service';

@ApiTags('media')
@Controller('media')
export class MediaController {
  constructor(
    private readonly media: MediaService,
    private readonly jwtService: JwtService,
    private readonly configService: ConfigService,
    private readonly accessRevoke: AccessTokenRevokeService,
  ) {}

  @Post('upload')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @ApiOperation({
    summary:
      'Upload image, video, or chat voice (.m4a). visibility=private → signed URL (avatars/cert cards). purpose=chat or conversationId → user-media/chat/ + cid-bound URL (participant JWT). Default public → signed-only disk (media/s/) + signed url, unsigned canonical path',
  })
  @ApiConsumes('multipart/form-data')
  @ApiBody({
    schema: {
      type: 'object',
      properties: {
        file: { type: 'string', format: 'binary' },
        visibility: {
          type: 'string',
          enum: ['public', 'private'],
          description:
            'public (default): feed/explore UUID path + longer-lived signed url. private: short-lived signed URL',
        },
        purpose: {
          type: 'string',
          enum: ['chat'],
          description:
            'chat: land under user-media/chat/ immediately (requires conversationId)',
        },
        conversationId: {
          type: 'string',
          format: 'uuid',
          description:
            'When set (or purpose=chat), file is chat-scoped; uploader must be a participant',
        },
      },
    },
  })
  @UseInterceptors(
    FileInterceptor('file', {
      storage: createTempDiskStorage('divehub-media'),
      // Processed underwater clips (≤60s) can exceed 100MB before client re-encode.
      limits: { fileSize: 250 * 1024 * 1024 },
    }),
  )
  async upload(
    @UploadedFile() file: Express.Multer.File | undefined,
    @Req() req: Request & { user?: { sub?: string } },
  ) {
    if (!file) {
      throw new BadRequestException('file required (field: file)');
    }
    try {
      if (!file.path && !file.buffer?.length) {
        throw new BadRequestException('file required (field: file)');
      }
      const body = req.body as
        | {
            visibility?: string;
            purpose?: string;
            conversationId?: string;
          }
        | undefined;
      const rawVis = String(body?.visibility ?? '')
        .trim()
        .toLowerCase();
      const purpose = String(body?.purpose ?? '').trim() || null;
      const conversationId = String(body?.conversationId ?? '').trim() || null;
      const visibility: MediaVisibility =
        rawVis === 'private' ||
        purpose?.toLowerCase() === 'chat' ||
        Boolean(conversationId)
          ? 'private'
          : 'public';
      return await this.media.saveFromUpload(file, {
        visibility,
        purpose,
        conversationId,
        userId: req.user?.sub ?? null,
      });
    } finally {
      await unlinkQuiet(file.path);
    }
  }

  @Post('resign')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @ApiOperation({
    summary:
      'Refresh an expired private or public media signed URL. Requires a previously valid ?exp=&sig= (expired OK). Conversation-scoped private URLs also require participant ACL.',
  })
  @ApiBody({
    schema: {
      type: 'object',
      required: ['url'],
      properties: {
        url: {
          type: 'string',
          description:
            'Private (/media/private/) or public (/media/files/) URL path including exp/sig',
        },
      },
    },
  })
  async resign(
    @Body() body: { url?: string },
    @Req() req: Request & { user?: { sub?: string } },
  ) {
    const url = String(body?.url ?? '').trim();
    if (!url) {
      throw new BadRequestException('url required');
    }
    const next = await this.media.resignPrivateMediaUrl(url, req.user?.sub);
    return { url: next, path: next.split('?')[0] };
  }

  /**
   * Public feed/explore media. No directory listing (UUID+ext only via getFileInfo).
   * Rate-limited (not SkipThrottle). Optional MEDIA_PUBLIC_REQUIRE_AUTH /
   * MEDIA_PUBLIC_REQUIRE_SIGNATURE — see MediaService.
   */
  @Throttle({ default: { limit: 240, ttl: 60_000 } })
  @Get('files/:name')
  @ApiOperation({
    summary:
      'Public feed/explore media (opaque UUID). New uploads are signed-only (disk under media/s/); legacy flat UUIDs stay unsigned-capable unless MEDIA_PUBLIC_REQUIRE_SIGNATURE (defaults on when unset outside development/local). API responses re-sign. No directory listing.',
  })
  async file(
    @Param('name') name: string,
    @Query('exp') exp: string | undefined,
    @Query('sig') sig: string | undefined,
    @Req() req: Request,
    @Res() res: Response,
  ) {
    // Reject path traversal / empty names before FS — getFileInfo also enforces.
    if (!name || name.includes('/') || name.includes('\\') || name.includes('..')) {
      throw new BadRequestException('Invalid media name');
    }
    const hasAuth = Boolean(await this.resolveAccessUserId(req));
    await this.media.verifyPublicMediaAccess(name, exp, sig, { hasAuth });
    // getFileInfo enforces UUID+ext, containment, and legacy-proof denylist.
    const { filePath, mime, size } = await this.media.getFileInfo(name);
    this.pipeMedia(req, res, filePath, mime, size, 'public', name);
  }

  /** Signed private bytes — rate-limited (no SkipThrottle bandwidth bypass). */
  @Throttle({ default: { limit: 240, ttl: 60_000 } })
  @Get('private/:name')
  @ApiOperation({
    summary:
      'Private user media. HMAC (?exp=&sig=) always required. Chat (user-media/chat/): ?cid= + JWT participant. uid-bound flat private (certs/drafts): JWT owner must match ?uid=. Avatars omit uid and stay HMAC-only for Coil.',
  })
  async privateFile(
    @Param('name') name: string,
    @Query('exp') exp: string | undefined,
    @Query('sig') sig: string | undefined,
    @Query('cid') cid: string | undefined,
    @Query('uid') uid: string | undefined,
    @Req() req: Request,
    @Res() res: Response,
  ) {
    const conversationId = cid?.trim() || null;
    const ownerUserId = uid?.trim() || null;
    // Always resolve JWT when present — chat-scoped files require participant ACL.
    // Must honor access denylist / revoke epoch (parity with JwtStrategy).
    const userId = await this.resolveAccessUserId(req);
    await this.media.assertPrivateMediaAccess(name, exp, sig, {
      conversationId,
      ownerUserId,
      userId,
    });
    const { filePath, mime, size } =
      await this.media.getPrivateUserMediaInfo(name);
    this.pipeMedia(req, res, filePath, mime, size, 'private', name);
  }

  /**
   * Optional Bearer parse for conversation-scoped / uid-bound private media
   * and signed public GETs. Avatars omit `uid`/`cid` and stay HMAC-only so
   * Coil can load without the owner's JWT. Revoked access JWTs are ignored.
   */
  private async resolveAccessUserId(req: Request): Promise<string | undefined> {
    const existing = (req as Request & { user?: { sub?: string } }).user?.sub;
    if (existing) return existing;
    const header = req.headers.authorization;
    if (!header || !header.toLowerCase().startsWith('bearer ')) {
      return undefined;
    }
    try {
      const token = header.slice(7).trim();
      const payload = this.jwtService.verify(token, {
        secret: resolveJwtSecret(this.configService),
      }) as {
        sub?: string;
        typ?: string;
        purpose?: string;
        jti?: string;
        iat?: number;
      };
      if (!isAccessJwtPayload(payload) || !payload.sub) return undefined;
      if (
        await this.accessRevoke.isAccessRevoked({
          userId: payload.sub,
          jti: typeof payload.jti === 'string' ? payload.jti : undefined,
          iat: typeof payload.iat === 'number' ? payload.iat : undefined,
        })
      ) {
        return undefined;
      }
      return payload.sub;
    } catch {
      return undefined;
    }
  }

  private pipeMedia(
    req: Request,
    res: Response,
    filePath: string,
    mime: string,
    size: number,
    cache: 'public' | 'private',
    downloadName?: string,
  ) {
    const cacheControl =
      cache === 'public'
        ? 'public, max-age=86400, immutable'
        : 'private, max-age=3600';
    const safeName = (downloadName || 'media').replace(/[^\w.\-]+/g, '_');
    // inline + filename: browsers display in-page; prevents forced download /
    // attachment sniffing. nosniff blocks MIME confusion.
    const contentDisposition = `inline; filename="${safeName}"`;
    const range = req.headers.range;

    if (range) {
      const match = /^bytes=(\d*)-(\d*)$/i.exec(range);
      if (match) {
        const start = match[1] ? parseInt(match[1], 10) : 0;
        const end = match[2] ? parseInt(match[2], 10) : size - 1;
        if (
          Number.isNaN(start) ||
          Number.isNaN(end) ||
          start > end ||
          start >= size
        ) {
          res.status(416).set({ 'Content-Range': `bytes */${size}` }).end();
          return;
        }
        const chunkSize = end - start + 1;
        res.status(206);
        res.set({
          'Content-Range': `bytes ${start}-${end}/${size}`,
          'Accept-Ranges': 'bytes',
          'Content-Length': String(chunkSize),
          'Content-Type': mime,
          'Content-Disposition': contentDisposition,
          'X-Content-Type-Options': 'nosniff',
          'Cache-Control': cacheControl,
        });
        createReadStream(filePath, { start, end }).pipe(res);
        return;
      }
    }

    res.status(200);
    res.set({
      'Accept-Ranges': 'bytes',
      'Content-Length': String(size),
      'Content-Type': mime,
      'Content-Disposition': contentDisposition,
      'X-Content-Type-Options': 'nosniff',
      'Cache-Control': cacheControl,
    });
    createReadStream(filePath).pipe(res);
  }
}
