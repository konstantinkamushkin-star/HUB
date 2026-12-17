import {
  Injectable,
  BadRequestException,
  ForbiddenException,
  NotFoundException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import * as fs from 'fs/promises';
import { createReadStream } from 'node:fs';
import * as path from 'path';
import { randomUUID } from 'crypto';
import { AdminVerificationRequestEntity } from '../admin/entities/admin-verification-request.entity';
import { ChatParticipant } from '../chat/entities/chat-participant.entity';
import { unlinkQuiet } from '../common/upload/temp-disk.storage';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import {
  extractPrivateMediaConversationId,
  extractPrivateMediaName,
  extractPrivateMediaOwnerUserId,
  extractPublicMediaName,
  privateMediaCanonicalPath,
  publicMediaCanonicalPath,
  refreshPrivateMediaSignature,
  refreshPublicMediaSignature,
  signPrivateMediaPath,
  signPublicMediaPath,
  verifyPrivateMediaSignature,
  verifyPrivateMediaSignatureAllowExpired,
  verifyPublicMediaSignature,
  withFreshPrivateMediaSignature,
  PRIVATE_MEDIA_SIGN_TTL_SEC,
  PUBLIC_MEDIA_SIGN_TTL_SEC,
} from './media-signed-url.util';
import {
  assertProofMagicBytes,
  assertUploadMagicBytes,
  readUploadHead,
} from './media-magic.util';
import { resolvePublicMediaRequireSignature } from './media-public-require-signature.util';

const ALLOWED_EXT = new Set([
  '.jpg',
  '.jpeg',
  '.png',
  '.webp',
  '.pdf',
  '.mp4',
  '.mov',
  '.m4a',
]);
const PROOF_ALLOWED_EXT = new Set(['.jpg', '.png', '.webp', '.pdf']);
const MAX_IMAGE_BYTES = 15 * 1024 * 1024;
const MAX_AUDIO_BYTES = 15 * 1024 * 1024;
const MAX_VIDEO_BYTES = 250 * 1024 * 1024;
/** Dive Editor / image-processing jobs may upload up to ~35MB before AI. */
const MAX_PROCESSED_IMAGE_BYTES = 35 * 1024 * 1024;
const MAX_PROOF_BYTES = 5 * 1024 * 1024;

const PRIVATE_PROOF_URL_PREFIX = '/api/v1/partner-registrations/proofs/';
const PUBLIC_MEDIA_URL_PREFIX = '/api/media/files/';
const LEGACY_PROOF_CACHE_MS = 60_000;

function envFlagTrue(raw: string | undefined): boolean {
  const v = String(raw ?? '')
    .trim()
    .toLowerCase();
  return v === '1' || v === 'true' || v === 'yes' || v === 'on';
}

export type MediaVisibility = 'public' | 'private';

const UUID_CONV =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

export type MediaSaveOpts = {
  maxBytes?: number;
  visibility?: MediaVisibility;
  /**
   * `chat` (or a non-empty `conversationId`) lands under `user-media/chat/`
   * and returns a cid-bound signed URL. Requires `conversationId` + uploader
   * participant JWT so HMAC-only never applies to chat bytes.
   */
  purpose?: string | null;
  conversationId?: string | null;
  /** Uploader user id — required when saving chat-scoped media. */
  userId?: string | null;
};

/**
 * Media storage under `uploads/media` (public feed/explore) and
 * `uploads/private/user-media` (avatars, chat, other user-private).
 *
 * Public GET (`/api/media/files/:name`) serves feed/explore UUID files.
 * New uploads land under `uploads/media/s/` (signed-only) and return
 * longer-lived signed `url`s; API responses re-sign `/api/media/files/…`.
 * Legacy flat UUID files migrate-on-read into `s/` (then signature-required
 * even when `MEDIA_PUBLIC_REQUIRE_SIGNATURE` is forced off). Private GET ACL:
 * - Chat (`user-media/chat/`): `cid` + JWT participant (HMAC-only rejected).
 * - uid-bound flat private (certs / contribution drafts): HMAC + JWT owner
 *   match (`uid` query claim === access JWT `sub`).
 * - Avatars / legacy flat private without `uid`: HMAC-only (Coil can load
 *   friends' avatars without the owner's JWT). Avatar signing strips `uid`.
 *
 * Partner ownership proofs use a separate private tree — see proof helpers.
 */
@Injectable()
export class MediaService {
  private readonly dir: string;
  /** New public uploads — always require `?exp=&sig=` regardless of env. */
  private readonly signedPublicDir: string;
  private readonly privateUserMediaDir: string;
  /** Chat attachments — require conversation `cid` + participant JWT. */
  private readonly chatPrivateDir: string;
  private readonly privateProofDir: string;
  private readonly signingSecret: string;
  private legacyProofMediaNames: Set<string> | null = null;
  private legacyProofCacheAt = 0;

  constructor(
    @InjectRepository(AdminVerificationRequestEntity)
    private readonly verificationRequests: Repository<AdminVerificationRequestEntity>,
    @InjectRepository(ChatParticipant)
    private readonly chatParticipants: Repository<ChatParticipant>,
    private readonly configService: ConfigService,
  ) {
    this.dir = path.join(process.cwd(), 'uploads', 'media');
    this.signedPublicDir = path.join(this.dir, 's');
    this.privateUserMediaDir = path.join(
      process.cwd(),
      'uploads',
      'private',
      'user-media',
    );
    this.chatPrivateDir = path.join(this.privateUserMediaDir, 'chat');
    this.privateProofDir = path.join(
      process.cwd(),
      'uploads',
      'private',
      'partner-proofs',
    );
    this.signingSecret = resolveJwtSecret(this.configService);
    void fs.mkdir(this.dir, { recursive: true });
    void fs.mkdir(this.signedPublicDir, { recursive: true });
    void fs.mkdir(this.privateUserMediaDir, { recursive: true });
    void fs.mkdir(this.chatPrivateDir, { recursive: true });
    void fs.mkdir(this.privateProofDir, { recursive: true });
  }

  /** Absolute directory for UUID-named media files (shared volume in multi-pod). */
  get mediaRoot(): string {
    return this.dir;
  }

  private safeName(stored: string): string {
    const base = path.basename(stored);
    if (!/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf|mp4|mov|m4a)$/i.test(base)) {
      throw new NotFoundException('Not found');
    }
    return base;
  }

  private safeProofName(stored: string): string {
    const base = path.basename(stored);
    if (!/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(base)) {
      throw new NotFoundException('Not found');
    }
    return base;
  }

  private mimeForExt(ext: string): string {
    if (ext === '.png') return 'image/png';
    if (ext === '.webp') return 'image/webp';
    if (ext === '.pdf') return 'application/pdf';
    if (ext === '.mp4') return 'video/mp4';
    if (ext === '.mov') return 'video/quicktime';
    if (ext === '.m4a') return 'audio/mp4';
    return 'image/jpeg';
  }

  private maxBytesForExt(norm: string, override?: number): number {
    if (override != null && override > 0) return override;
    if (norm === '.mp4' || norm === '.mov') return MAX_VIDEO_BYTES;
    if (norm === '.m4a') return MAX_AUDIO_BYTES;
    return MAX_IMAGE_BYTES;
  }

  private normalizeExt(originalName: string): string {
    const ext = (
      path.extname(originalName || '').toLowerCase() || '.jpg'
    ) as string;
    return ext === '.jpeg' ? '.jpg' : ext;
  }

  /** Ensure resolved path stays under a trusted root (blocks symlink escape). */
  private async assertInsideRoot(
    rootDir: string,
    candidate: string,
  ): Promise<string> {
    let rootReal: string;
    try {
      rootReal = await fs.realpath(rootDir);
    } catch {
      throw new NotFoundException('Not found');
    }
    let fileReal: string;
    try {
      fileReal = await fs.realpath(candidate);
    } catch {
      throw new NotFoundException('Not found');
    }
    const prefix = rootReal.endsWith(path.sep)
      ? rootReal
      : rootReal + path.sep;
    if (fileReal !== rootReal && !fileReal.startsWith(prefix)) {
      throw new NotFoundException('Not found');
    }
    return fileReal;
  }

  private async assertInsideMediaRoot(candidate: string): Promise<string> {
    return this.assertInsideRoot(this.dir, candidate);
  }

  /**
   * Extract a public-media filename from a relative or absolute URL.
   * Accepts `/api/media/files/<uuid>.ext` and `https://host/.../api/media/files/<uuid>.ext`.
   */
  extractPublicMediaName(rawUrl: string): string | null {
    return extractPublicMediaName(rawUrl);
  }

  /** When true, public GET requires Bearer JWT or a valid `?exp=&sig=`. */
  publicMediaRequireAuth(): boolean {
    return envFlagTrue(this.configService.get<string>('MEDIA_PUBLIC_REQUIRE_AUTH'));
  }

  /**
   * When true, public GET requires a valid (non-expired) signature — no UUID-only.
   * Unset env: default true outside explicit `development`/`local` (clients
   * already consume signed feed URLs + resign). Set explicitly to `false` to
   * keep legacy unsigned UUID open (new `uploads/media/s/` files still locked).
   */
  publicMediaRequireSignature(): boolean {
    return resolvePublicMediaRequireSignature(
      this.configService.get<string>('MEDIA_PUBLIC_REQUIRE_SIGNATURE'),
      this.configService.get<string>('NODE_ENV'),
    );
  }

  signPublicName(filename: string): string {
    return signPublicMediaPath(
      filename,
      this.signingSecret,
      PUBLIC_MEDIA_SIGN_TTL_SEC,
    );
  }

  /** True when the public file lives under the signed-only subtree. */
  async isSignedOnlyPublicMedia(stored: string): Promise<boolean> {
    const name = this.safeName(stored);
    const fp = path.join(this.signedPublicDir, name);
    try {
      const fileReal = await this.assertInsideRoot(this.signedPublicDir, fp);
      const st = await fs.stat(fileReal);
      return st.isFile() && st.size > 0;
    } catch {
      return false;
    }
  }

  /** True when the private file lives under the chat-scoped subtree. */
  async isChatScopedPrivateMedia(stored: string): Promise<boolean> {
    const name = this.safeName(stored);
    const fp = path.join(this.chatPrivateDir, name);
    try {
      const fileReal = await this.assertInsideRoot(this.chatPrivateDir, fp);
      const st = await fs.stat(fileReal);
      return st.isFile() && st.size > 0;
    } catch {
      return false;
    }
  }

  async verifyPublicMediaAccess(
    name: string,
    exp: string | undefined,
    sig: string | undefined,
    opts?: { hasAuth?: boolean },
  ): Promise<void> {
    const hasValidSig = verifyPublicMediaSignature(
      name,
      exp,
      sig,
      this.signingSecret,
    );
    const presentedSig = Boolean(String(exp ?? '').trim() || String(sig ?? '').trim());
    if (presentedSig && !hasValidSig) {
      // Tampered or expired signature — do not fall through to UUID-only.
      throw new UnauthorizedException('Invalid or expired media signature');
    }
    const signedOnly = await this.isSignedOnlyPublicMedia(name);
    if (signedOnly || this.publicMediaRequireSignature()) {
      if (!hasValidSig) {
        throw new UnauthorizedException(
          'Public media requires a valid signed URL',
        );
      }
      return;
    }
    if (this.publicMediaRequireAuth()) {
      if (!hasValidSig && !opts?.hasAuth) {
        throw new UnauthorizedException(
          'Public media requires authentication or a valid signed URL',
        );
      }
    }
  }

  /**
   * Extract a legacy public-media proof filename from a relative or absolute URL.
   * Accepts `/api/media/files/<uuid>.ext` and `https://host/.../api/media/files/<uuid>.ext`.
   */
  extractLegacyPublicProofName(rawUrl: string): string | null {
    const name = this.extractPublicMediaName(rawUrl);
    if (!name || !/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(name)) {
      return null;
    }
    return name;
  }

  /**
   * Best-effort unlink of media files.
   * Default: public `/api/media/files/` only — dive-log/feed soft-delete must
   * not delete private avatars/certs/chat by planting foreign URLs.
   * Pass `includePrivate: true` for GDPR account wipe of the owner's media
   * (user-media, chat, and partner ownership proofs).
   * Limits: UUID names only; no-op if missing/other pod FS;
   * does not scan for copies still referenced by other users' rows (callers
   * that soft-delete should pre-filter unreferenced public names).
   */
  async bestEffortUnlinkPublicUrls(
    urls: Array<string | null | undefined>,
    opts?: { includePrivate?: boolean },
  ): Promise<number> {
    const includePrivate = opts?.includePrivate === true;
    const seen = new Set<string>();
    let removed = 0;
    for (const raw of urls) {
      const publicName = this.extractPublicMediaName(raw || '');
      const proofName =
        !publicName && includePrivate
          ? this.extractPartnerProofFilename(raw || '')
          : null;
      const privateName =
        publicName || proofName
          ? null
          : this.extractPrivateMediaName(raw || '');
      if (!publicName && !proofName && privateName && !includePrivate) {
        continue;
      }
      const name = publicName || proofName || privateName;
      if (!name) continue;
      const key = publicName
        ? `pub:${name.toLowerCase()}`
        : proofName
          ? `proof:${name.toLowerCase()}`
          : `priv:${name.toLowerCase()}`;
      if (seen.has(key)) continue;
      seen.add(key);
      try {
        if (publicName) {
          // Prefer signed-only subtree, then legacy flat.
          let unlinked = false;
          for (const root of [this.signedPublicDir, this.dir]) {
            try {
              const fp = path.join(root, name);
              const fileReal = await this.assertInsideRoot(root, fp);
              await unlinkQuiet(fileReal);
              unlinked = true;
              break;
            } catch {
              // try next root
            }
          }
          if (unlinked) removed += 1;
        } else if (proofName) {
          try {
            const fp = path.join(this.privateProofDir, name);
            const fileReal = await this.assertInsideRoot(
              this.privateProofDir,
              fp,
            );
            await unlinkQuiet(fileReal);
            removed += 1;
            this.invalidateLegacyProofCache();
          } catch {
            // Missing / other pod
          }
        } else {
          let unlinked = false;
          for (const root of [this.chatPrivateDir, this.privateUserMediaDir]) {
            try {
              const fp = path.join(root, name);
              const fileReal = await this.assertInsideRoot(root, fp);
              await unlinkQuiet(fileReal);
              unlinked = true;
              break;
            } catch {
              // try next root
            }
          }
          if (unlinked) removed += 1;
        }
      } catch {
        // Missing file / FS race / other pod — ignore.
      }
    }
    return removed;
  }

  /**
   * Filename from private partner-proof URL
   * (`/api/v1/partner-registrations/proofs/<uuid>.ext`).
   */
  extractPartnerProofFilename(rawUrl: string): string | null {
    const raw = (rawUrl || '').trim();
    if (!raw) return null;
    let pathname = raw;
    try {
      if (/^https?:\/\//i.test(raw)) {
        pathname = new URL(raw).pathname || '';
      }
    } catch {
      return null;
    }
    const idx = pathname.indexOf(PRIVATE_PROOF_URL_PREFIX);
    if (idx < 0) return null;
    const base = pathname
      .slice(idx + PRIVATE_PROOF_URL_PREFIX.length)
      .split('?')[0]
      .split('#')[0];
    if (!/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(base)) {
      return null;
    }
    return base;
  }

  /**
   * Filenames under uploads/media that appear as partner proofDocumentUrl
   * (legacy path). Cached briefly — media GET is hot.
   */
  private async getLegacyProofMediaNames(): Promise<Set<string>> {
    const now = Date.now();
    if (
      this.legacyProofMediaNames &&
      now - this.legacyProofCacheAt < LEGACY_PROOF_CACHE_MS
    ) {
      return this.legacyProofMediaNames;
    }
    const rows = await this.verificationRequests
      .createQueryBuilder('r')
      .select(`r.documents->>'proofDocumentUrl'`, 'url')
      .where(
        `(r.documents->>'proofDocumentUrl' LIKE :prefix OR r.documents->>'proofDocumentUrl' LIKE :contains)`,
        {
          prefix: `${PUBLIC_MEDIA_URL_PREFIX}%`,
          contains: `%${PUBLIC_MEDIA_URL_PREFIX}%`,
        },
      )
      .getRawMany<{ url: string | null }>();
    const set = new Set<string>();
    for (const row of rows) {
      const name = this.extractLegacyPublicProofName(row.url || '');
      if (name) {
        set.add(name.toLowerCase());
      }
    }
    this.legacyProofMediaNames = set;
    this.legacyProofCacheAt = now;
    return set;
  }

  /** Drop denylist cache (e.g. after migrating a legacy proof). */
  invalidateLegacyProofCache(): void {
    this.legacyProofMediaNames = null;
    this.legacyProofCacheAt = 0;
  }

  async isRegisteredLegacyPartnerProof(stored: string): Promise<boolean> {
    const name = path.basename(stored).toLowerCase();
    if (!/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(name)) {
      return false;
    }
    const set = await this.getLegacyProofMediaNames();
    return set.has(name);
  }

  private async persistFromSource(
    destDir: string,
    source: { buffer?: Buffer; path?: string },
    filename: string,
    maxBytes: number,
  ): Promise<string> {
    await fs.mkdir(destDir, { recursive: true });
    const fp = path.join(destDir, filename);

    if (source.path) {
      const st = await fs.stat(source.path);
      if (!st.isFile() || st.size <= 0) {
        throw new BadRequestException('Invalid or too large file');
      }
      if (st.size > maxBytes) {
        throw new BadRequestException('Invalid or too large file');
      }
      try {
        await fs.rename(source.path, fp);
      } catch {
        await fs.copyFile(source.path, fp);
        await unlinkQuiet(source.path);
      }
      return fp;
    }

    const buffer = source.buffer;
    if (!buffer?.length) {
      throw new BadRequestException('Invalid or too large file');
    }
    if (buffer.length > maxBytes) {
      throw new BadRequestException('Invalid or too large file');
    }
    await fs.writeFile(fp, buffer);
    return fp;
  }

  async save(
    buffer: Buffer,
    originalName: string,
    opts?: MediaSaveOpts,
  ): Promise<{ path: string; url: string; filePath: string; filename: string }> {
    return this.saveFromSource(
      { buffer },
      originalName,
      opts,
    );
  }

  /**
   * Persist a multer upload (disk path preferred).
   * `visibility: 'private'` → user-media tree + signed `url` (canonical `path`).
   * `purpose=chat` or `conversationId` → `user-media/chat/` + cid-bound URL
   * (participant JWT required on GET; no HMAC-only window).
   * Default `public` keeps feed/explore UUID GET working without client changes.
   */
  async saveFromUpload(
    file: Express.Multer.File,
    opts?: MediaSaveOpts,
  ): Promise<{ path: string; url: string; filePath: string; filename: string }> {
    return this.saveFromSource(
      { buffer: file.buffer, path: file.path },
      file.originalname || 'photo.jpg',
      opts,
    );
  }

  private async assertChatUploadParticipant(
    conversationId: string,
    userId: string,
  ): Promise<void> {
    const row = await this.chatParticipants.findOne({
      where: {
        conversationId,
        participantType: 'user',
        participantId: userId,
      },
    });
    if (!row) {
      throw new ForbiddenException(
        'Not a participant of this conversation media',
      );
    }
  }

  private async saveFromSource(
    source: { buffer?: Buffer; path?: string },
    originalName: string,
    opts?: MediaSaveOpts,
  ): Promise<{ path: string; url: string; filePath: string; filename: string }> {
    const norm = this.normalizeExt(originalName);
    if (!ALLOWED_EXT.has(norm)) {
      throw new BadRequestException(
        'Only jpg, png, webp, pdf, mp4, mov, m4a are allowed',
      );
    }
    const head = await readUploadHead(source, 32);
    assertUploadMagicBytes(head, norm);
    const maxBytes = this.maxBytesForExt(norm, opts?.maxBytes);
    const id = randomUUID();
    const filename = `${id}${norm}`;
    const purpose = String(opts?.purpose ?? '')
      .trim()
      .toLowerCase();
    const conversationId = String(opts?.conversationId ?? '').trim() || null;
    const isChatUpload =
      purpose === 'chat' || (conversationId != null && UUID_CONV.test(conversationId));
    const visibility: MediaVisibility =
      opts?.visibility === 'private' || isChatUpload ? 'private' : 'public';

    if (isChatUpload) {
      if (!conversationId || !UUID_CONV.test(conversationId)) {
        throw new BadRequestException(
          'conversationId required for chat media uploads',
        );
      }
      const userId = String(opts?.userId ?? '').trim();
      if (!userId) {
        throw new UnauthorizedException(
          'Chat media uploads require authentication',
        );
      }
      await this.assertChatUploadParticipant(conversationId, userId);
      const fp = await this.persistFromSource(
        this.chatPrivateDir,
        source,
        filename,
        maxBytes,
      );
      const canonical = privateMediaCanonicalPath(filename);
      return {
        path: canonical,
        url: signPrivateMediaPath(filename, this.signingSecret, {
          conversationId,
        }),
        filePath: fp,
        filename,
      };
    }

    // Public → signed-only subtree (`s/`); private avatars/certs → flat user-media.
    const destDir =
      visibility === 'private' ? this.privateUserMediaDir : this.signedPublicDir;
    const fp = await this.persistFromSource(
      destDir,
      source,
      filename,
      maxBytes,
    );
    if (visibility === 'private') {
      const canonical = privateMediaCanonicalPath(filename);
      const ownerUserId = String(opts?.userId ?? '').trim() || null;
      return {
        path: canonical,
        url: signPrivateMediaPath(filename, this.signingSecret, {
          ownerUserId,
        }),
        filePath: fp,
        filename,
      };
    }
    // Canonical path stays unsigned for DB/feed storage; `url` is signed for
    // immediate client display (longer TTL than private). File on disk is under
    // `s/` so unsigned UUID GET is rejected even when legacy mode is enabled.
    const publicPath = publicMediaCanonicalPath(filename);
    return {
      path: publicPath,
      url: signPublicMediaPath(
        filename,
        this.signingSecret,
        PUBLIC_MEDIA_SIGN_TTL_SEC,
      ),
      filePath: fp,
      filename,
    };
  }

  /** Re-sign private media URLs in API responses; leave public URLs unchanged. */
  withFreshSignature(
    url: string | null | undefined,
    conversationId?: string | null,
  ): string | null {
    return withFreshPrivateMediaSignature(url, this.signingSecret, {
      ttlSec: PRIVATE_MEDIA_SIGN_TTL_SEC,
      conversationId,
    });
  }

  /**
   * Verify HMAC (and optional conversation / owner claims).
   * - Chat (`user-media/chat/`): `cid` + JWT participant — HMAC-only rejected.
   * - uid-bound flat private (certs / drafts): HMAC + JWT `sub` === `uid`.
   * - No `uid` (avatars / legacy): HMAC-only so Coil can load without owner JWT.
   */
  async assertPrivateMediaAccess(
    name: string,
    exp: string | undefined,
    sig: string | undefined,
    opts?: {
      conversationId?: string | null;
      ownerUserId?: string | null;
      userId?: string | null;
    },
  ): Promise<void> {
    const cid = opts?.conversationId?.trim() || null;
    const uid = opts?.ownerUserId?.trim() || null;
    const chatScoped = await this.isChatScopedPrivateMedia(name);
    if (chatScoped && !cid) {
      throw new UnauthorizedException(
        'Chat media requires a conversation-scoped signed URL',
      );
    }
    // cid-bound URLs must only serve files that live under chat/ — otherwise a
    // forged/planted flat private UUID (avatar/cert) could be read via chat ACL.
    if (cid && !chatScoped) {
      throw new UnauthorizedException(
        'Conversation-scoped signature does not match chat media storage',
      );
    }
    if (
      !verifyPrivateMediaSignature(
        name,
        exp,
        sig,
        this.signingSecret,
        cid,
        uid,
      )
    ) {
      throw new UnauthorizedException('Invalid or expired media signature');
    }
    if (!cid) {
      // uid-bound certs/drafts: capability URL alone is not enough once leaked.
      if (uid) {
        const userId = opts?.userId?.trim();
        if (!userId || userId !== uid) {
          throw new ForbiddenException(
            'Only the media owner can access this signed URL',
          );
        }
      }
      return;
    }
    const userId = opts?.userId?.trim();
    if (!userId) {
      throw new UnauthorizedException(
        'Conversation-scoped media requires authentication',
      );
    }
    const row = await this.chatParticipants.findOne({
      where: {
        conversationId: cid,
        participantType: 'user',
        participantId: userId,
      },
    });
    if (!row) {
      throw new ForbiddenException(
        'Not a participant of this conversation media',
      );
    }
  }

  /**
   * Authenticated clients (Coil / iOS) can refresh an expired private or public
   * signed URL when they still hold a previously valid HMAC. UUID alone is not
   * enough. Conversation-scoped private URLs also require participant ACL.
   */
  async resignPrivateMediaUrl(
    rawUrl: string,
    userId?: string | null,
  ): Promise<string> {
    const privateName = extractPrivateMediaName(rawUrl);
    if (privateName && (await this.isChatScopedPrivateMedia(privateName))) {
      // Do not re-issue HMAC-only URLs for chat files (leak → indefinite access).
      let incomingCid: string | null = null;
      try {
        const u = /^https?:\/\//i.test(rawUrl)
          ? new URL(rawUrl)
          : new URL(rawUrl, 'http://local.invalid');
        const rawCid = u.searchParams.get('cid')?.trim() ?? '';
        incomingCid =
          /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
            rawCid,
          )
            ? rawCid
            : null;
      } catch {
        incomingCid = null;
      }
      if (!incomingCid) {
        throw new UnauthorizedException(
          'Chat media requires a conversation-scoped signed URL',
        );
      }
    }
    const privateNext = refreshPrivateMediaSignature(
      rawUrl,
      this.signingSecret,
    );
    if (privateNext) {
      const cid = (() => {
        try {
          const u = /^https?:\/\//i.test(privateNext)
            ? new URL(privateNext)
            : new URL(privateNext, 'http://local.invalid');
          return u.searchParams.get('cid')?.trim() || null;
        } catch {
          return null;
        }
      })();
      if (cid) {
        if (!userId) {
          throw new UnauthorizedException(
            'Conversation-scoped media requires authentication',
          );
        }
        const row = await this.chatParticipants.findOne({
          where: {
            conversationId: cid,
            participantType: 'user',
            participantId: userId,
          },
        });
        if (!row) {
          throw new ForbiddenException(
            'Not a participant of this conversation media',
          );
        }
      }
      // uid-bound non-chat private (certs / contribution drafts): only owner
      // may refresh. Legacy / avatar URLs omit uid so friends' Coil can resign.
      const uid = extractPrivateMediaOwnerUserId(privateNext);
      if (uid) {
        if (!userId || userId !== uid) {
          throw new ForbiddenException(
            'Only the media owner can refresh this signed URL',
          );
        }
      }
      return privateNext;
    }

    const publicNext = refreshPublicMediaSignature(rawUrl, this.signingSecret);
    if (publicNext) {
      return publicNext;
    }

    throw new UnauthorizedException('Invalid or expired media signature');
  }

  extractPrivateMediaName(rawUrl: string): string | null {
    return extractPrivateMediaName(rawUrl);
  }

  /**
   * Ownership / registration proofs — stored under uploads/private (not world-readable).
   * Served only via authenticated admin GET on partner-registrations.
   */
  async savePrivatePartnerProofFromUpload(
    file: Express.Multer.File,
  ): Promise<{ path: string; url: string; filePath: string; filename: string }> {
    const originalName = file.originalname || 'proof.jpg';
    const norm = this.normalizeExt(originalName);
    if (!PROOF_ALLOWED_EXT.has(norm)) {
      throw new BadRequestException('Only jpg, png, webp, pdf are allowed');
    }
    // Extension alone is not enough — sniff magic bytes before private persist.
    const head = await readUploadHead(
      { buffer: file.buffer, path: file.path },
      32,
    );
    assertProofMagicBytes(head, norm);
    const id = randomUUID();
    const filename = `${id}${norm}`;
    const fp = await this.persistFromSource(
      this.privateProofDir,
      { buffer: file.buffer, path: file.path },
      filename,
      MAX_PROOF_BYTES,
    );
    const privatePath = `${PRIVATE_PROOF_URL_PREFIX}${filename}`;
    return { path: privatePath, url: privatePath, filePath: fp, filename };
  }

  /**
   * Move a legacy public-media proof into private storage and remove the
   * world-readable copy. Returns the private proof URL.
   */
  async migratePublicMediaProofToPrivate(
    stored: string,
  ): Promise<{ path: string; url: string; filename: string }> {
    const name = this.safeProofName(stored);
    const src = path.join(this.dir, name);
    const srcReal = await this.assertInsideMediaRoot(src);
    const st = await fs.stat(srcReal);
    if (!st.isFile() || st.size <= 0 || st.size > MAX_PROOF_BYTES) {
      throw new BadRequestException('Invalid or too large proof file');
    }
    const dest = path.join(this.privateProofDir, name);
    await fs.mkdir(this.privateProofDir, { recursive: true });
    try {
      await fs.rename(srcReal, dest);
    } catch {
      await fs.copyFile(srcReal, dest);
      await unlinkQuiet(srcReal);
    }
    this.invalidateLegacyProofCache();
    const privatePath = `${PRIVATE_PROOF_URL_PREFIX}${name}`;
    return { path: privatePath, url: privatePath, filename: name };
  }

  /**
   * Move a legacy public user-media file (avatar / chat / cert card) into
   * `uploads/private/user-media` and remove the world-readable copy.
   * Returns the canonical private path (unsigned).
   */
  async migratePublicUserMediaToPrivate(
    stored: string,
  ): Promise<{ path: string; url: string; filename: string }> {
    const name = this.safeName(stored);
    const dest = path.join(this.privateUserMediaDir, name);
    await fs.mkdir(this.privateUserMediaDir, { recursive: true });

    // Already migrated on disk (DB still points at public) — just rewrite URL.
    try {
      const destReal = await this.assertInsideRoot(
        this.privateUserMediaDir,
        dest,
      );
      const destStat = await fs.stat(destReal);
      if (destStat.isFile() && destStat.size > 0) {
        const canonical = privateMediaCanonicalPath(name);
        return {
          path: canonical,
          url: signPrivateMediaPath(name, this.signingSecret),
          filename: name,
        };
      }
    } catch {
      // fall through to public → private move
    }

    let srcReal: string | null = null;
    for (const root of [this.signedPublicDir, this.dir]) {
      try {
        const src = path.join(root, name);
        srcReal = await this.assertInsideRoot(root, src);
        break;
      } catch {
        srcReal = null;
      }
    }
    if (!srcReal) {
      throw new BadRequestException('Invalid media file');
    }
    const st = await fs.stat(srcReal);
    if (!st.isFile() || st.size <= 0) {
      throw new BadRequestException('Invalid media file');
    }
    if (st.size > this.maxBytesForExt(path.extname(name).toLowerCase())) {
      throw new BadRequestException('Invalid or too large file');
    }
    try {
      await fs.rename(srcReal, dest);
    } catch {
      await fs.copyFile(srcReal, dest);
      await unlinkQuiet(srcReal);
    }
    const canonical = privateMediaCanonicalPath(name);
    return {
      path: canonical,
      url: signPrivateMediaPath(name, this.signingSecret),
      filename: name,
    };
  }

  /**
   * If `rawUrl` is legacy `/api/media/files/...`, move it to private user-media
   * and return the canonical private path. Private / other URLs unchanged
   * (query stripped for private). Missing files leave the original URL.
   */
  async ensurePrivateUserMediaUrl(
    rawUrl: string | null | undefined,
  ): Promise<string | null> {
    if (rawUrl == null) return null;
    const trimmed = String(rawUrl).trim();
    if (!trimmed) return null;
    const privateName = extractPrivateMediaName(trimmed);
    if (privateName) {
      return privateMediaCanonicalPath(privateName);
    }
    const publicName = this.extractPublicMediaName(trimmed);
    if (!publicName) return trimmed;
    try {
      const moved = await this.migratePublicUserMediaToPrivate(publicName);
      return moved.path;
    } catch {
      return trimmed;
    }
  }

  /**
   * Move a private user-media file into the chat-scoped subtree so GET requires
   * `cid` + participant JWT. Idempotent when already under `chat/`.
   *
   * Flat private (avatar/cert) files are relocated only when the caller presents
   * a once-valid signed URL bound to `ownerUserId` (uid) or this conversation
   * (cid). Bare UUID / stripped paths cannot steal another user's private file.
   */
  async ensureChatScopedPrivateMedia(
    rawUrl: string | null | undefined,
    opts?: { ownerUserId?: string | null; conversationId?: string | null },
  ): Promise<string | null> {
    if (rawUrl == null) return null;
    const trimmed = String(rawUrl).trim();
    if (!trimmed) return null;

    const ownerUserId = opts?.ownerUserId?.trim() || null;
    const conversationId = opts?.conversationId?.trim() || null;

    // Public feed media may be attached to chat — copy under a new UUID into
    // chat/ (never migrate/unlink the public feed asset).
    const publicName = this.extractPublicMediaName(trimmed);
    if (publicName) {
      return this.copyPublicMediaIntoChatScope(publicName);
    }

    const name = extractPrivateMediaName(trimmed);
    if (!name) {
      // Refuse off-origin / non-media URLs (Coil / tracking pixel fuel).
      // On-read migrate (no ownerUserId): drop to null so callers can clear.
      if (ownerUserId) {
        throw new BadRequestException(
          'Chat attachments must be DiveHub media URLs',
        );
      }
      return null;
    }

    if (await this.isChatScopedPrivateMedia(name)) {
      // Already chat-scoped: on send, require the URL's cid matches this
      // conversation (block cross-chat UUID reuse). On-read migrate has no
      // conversationId and only rewrites paths for messages already stored.
      if (ownerUserId && conversationId) {
        const urlCid = extractPrivateMediaConversationId(trimmed);
        if (urlCid && urlCid !== conversationId) {
          throw new ForbiddenException(
            'Chat attachment belongs to a different conversation',
          );
        }
        // Bare UUID of another chat's file — require cid-bound proof.
        if (!urlCid) {
          throw new ForbiddenException(
            'Chat attachment must include a conversation-scoped signature',
          );
        }
      }
      return privateMediaCanonicalPath(name);
    }

    return this.relocateFlatPrivateToChatIfAllowed(trimmed, {
      ownerUserId,
      conversationId,
    });
  }

  /**
   * Copy a public/signed-public media file into `user-media/chat/` under a new
   * UUID. Leaves the public source intact so feed/explore URLs keep working.
   */
  private async copyPublicMediaIntoChatScope(
    publicStored: string,
  ): Promise<string> {
    const name = this.safeName(publicStored);
    let srcReal: string | null = null;
    for (const root of [this.signedPublicDir, this.dir]) {
      try {
        const src = path.join(root, name);
        srcReal = await this.assertInsideRoot(root, src);
        break;
      } catch {
        srcReal = null;
      }
    }
    if (!srcReal) {
      throw new BadRequestException('Media file not found');
    }
    const st = await fs.stat(srcReal);
    if (!st.isFile() || st.size <= 0) {
      throw new BadRequestException('Invalid media file');
    }
    const ext = path.extname(name).toLowerCase();
    if (st.size > this.maxBytesForExt(ext)) {
      throw new BadRequestException('Invalid or too large file');
    }
    const newName = `${randomUUID()}${ext}`;
    const dest = path.join(this.chatPrivateDir, newName);
    await fs.mkdir(this.chatPrivateDir, { recursive: true });
    await fs.copyFile(srcReal, dest);
    return privateMediaCanonicalPath(newName);
  }

  /**
   * True when rawUrl carries a once-valid HMAC proving the sender owns the flat
   * private file (uid) or it was already bound to this conversation (cid).
   */
  private assertMayRelocateFlatPrivateToChat(
    rawUrl: string,
    name: string,
    opts: { ownerUserId?: string | null; conversationId?: string | null },
  ): boolean {
    let exp: string | undefined;
    let sig: string | undefined;
    try {
      const u = /^https?:\/\//i.test(rawUrl)
        ? new URL(rawUrl)
        : new URL(rawUrl, 'http://local.invalid');
      exp = u.searchParams.get('exp') ?? undefined;
      sig = u.searchParams.get('sig') ?? undefined;
    } catch {
      return false;
    }
    if (!exp || !sig) return false;

    const urlUid = extractPrivateMediaOwnerUserId(rawUrl);
    const urlCid = extractPrivateMediaConversationId(rawUrl);
    const ownerUserId = opts.ownerUserId?.trim() || null;
    const conversationId = opts.conversationId?.trim() || null;

    if (
      ownerUserId &&
      urlUid === ownerUserId &&
      verifyPrivateMediaSignatureAllowExpired(
        name,
        exp,
        sig,
        this.signingSecret,
        null,
        ownerUserId,
      )
    ) {
      return true;
    }
    if (
      conversationId &&
      urlCid === conversationId &&
      verifyPrivateMediaSignatureAllowExpired(
        name,
        exp,
        sig,
        this.signingSecret,
        conversationId,
        urlUid,
      )
    ) {
      return true;
    }
    return false;
  }

  private async relocateFlatPrivateToChatIfAllowed(
    rawOrPrivatePath: string,
    opts: {
      ownerUserId?: string | null;
      conversationId?: string | null;
      allowOwnerlessPublicMigrate?: boolean;
    },
  ): Promise<string | null> {
    const privatePath =
      (await this.ensurePrivateUserMediaUrl(rawOrPrivatePath)) ??
      rawOrPrivatePath;
    const name = extractPrivateMediaName(privatePath);
    if (!name) return privatePath;

    if (await this.isChatScopedPrivateMedia(name)) {
      return privateMediaCanonicalPath(name);
    }

    // Fresh public→private migrate has no sig on the new path — only allow when
    // explicitly opted in (on-read legacy public attachments).
    if (opts.allowOwnerlessPublicMigrate) {
      // fall through to move
    } else if (
      !this.assertMayRelocateFlatPrivateToChat(rawOrPrivatePath, name, opts) &&
      !this.assertMayRelocateFlatPrivateToChat(privatePath, name, opts)
    ) {
      if (opts.ownerUserId) {
        throw new ForbiddenException(
          'Chat attachment must be a chat upload or a signed URL you own',
        );
      }
      return privateMediaCanonicalPath(name);
    }

    const dest = path.join(this.chatPrivateDir, name);
    await fs.mkdir(this.chatPrivateDir, { recursive: true });
    try {
      const destReal = await this.assertInsideRoot(this.chatPrivateDir, dest);
      const destStat = await fs.stat(destReal);
      if (destStat.isFile() && destStat.size > 0) {
        return privateMediaCanonicalPath(name);
      }
    } catch {
      // need to move from flat user-media
    }

    const src = path.join(this.privateUserMediaDir, name);
    try {
      const srcReal = await this.assertInsideRoot(
        this.privateUserMediaDir,
        src,
      );
      if (srcReal.startsWith(this.chatPrivateDir + path.sep)) {
        return privateMediaCanonicalPath(name);
      }
      const st = await fs.stat(srcReal);
      if (!st.isFile() || st.size <= 0) {
        return privateMediaCanonicalPath(name);
      }
      try {
        await fs.rename(srcReal, dest);
      } catch {
        await fs.copyFile(srcReal, dest);
        await unlinkQuiet(srcReal);
      }
    } catch {
      // Missing flat file — leave canonical path; GET will 404 if truly gone.
    }
    return privateMediaCanonicalPath(name);
  }

  /**
   * Copy private user-media into the public signed-only tree (e.g. contribution
   * photos published onto a dive site). Returns the public `/api/media/files/...`
   * path. Idempotent if already public or already copied.
   * Never copies chat-scoped files (would turn chat leaks into public media).
   */
  async publishPrivateUserMediaToPublic(
    rawUrl: string | null | undefined,
  ): Promise<string | null> {
    if (rawUrl == null) return null;
    const trimmed = String(rawUrl).trim();
    if (!trimmed) return null;
    const publicName = this.extractPublicMediaName(trimmed);
    if (publicName) {
      return `${PUBLIC_MEDIA_URL_PREFIX}${publicName}`;
    }
    const privateName = extractPrivateMediaName(trimmed);
    if (!privateName) return trimmed;

    if (await this.isChatScopedPrivateMedia(privateName)) {
      throw new BadRequestException(
        'Chat media cannot be published to the public media tree',
      );
    }

    const dest = path.join(this.signedPublicDir, privateName);
    await fs.mkdir(this.signedPublicDir, { recursive: true });
    try {
      const destReal = await this.assertInsideRoot(this.signedPublicDir, dest);
      const st = await fs.stat(destReal);
      if (st.isFile() && st.size > 0) {
        return `${PUBLIC_MEDIA_URL_PREFIX}${privateName}`;
      }
    } catch {
      // need to copy from private
    }

    // Also treat legacy flat public as already published.
    try {
      const legacy = path.join(this.dir, privateName);
      const legacyReal = await this.assertInsideMediaRoot(legacy);
      const st = await fs.stat(legacyReal);
      if (st.isFile() && st.size > 0) {
        return `${PUBLIC_MEDIA_URL_PREFIX}${privateName}`;
      }
    } catch {
      // continue
    }

    let srcReal: string | null = null;
    try {
      const src = path.join(this.privateUserMediaDir, privateName);
      srcReal = await this.assertInsideRoot(this.privateUserMediaDir, src);
      // Refuse chat subtree even if path join somehow reaches it.
      if (srcReal.startsWith(this.chatPrivateDir + path.sep)) {
        throw new BadRequestException(
          'Chat media cannot be published to the public media tree',
        );
      }
    } catch (e) {
      if (e instanceof BadRequestException) throw e;
      srcReal = null;
    }
    if (!srcReal) {
      throw new BadRequestException('Invalid media file');
    }
    const st = await fs.stat(srcReal);
    if (!st.isFile() || st.size <= 0) {
      throw new BadRequestException('Invalid media file');
    }
    await fs.copyFile(srcReal, dest);
    return `${PUBLIC_MEDIA_URL_PREFIX}${privateName}`;
  }

  /**
   * Contribution drafts: private owned uploads only. Bare public
   * `/api/media/files/…` URLs are rejected so approve cannot republish
   * someone else's feed media onto a dive site.
   */
  async assertContributionPrivateMediaUrl(
    rawUrl: string,
    submitterUserId: string,
  ): Promise<string> {
    const trimmed = String(rawUrl ?? '').trim();
    if (!trimmed) {
      throw new BadRequestException('Invalid media URL');
    }
    if (this.extractPublicMediaName(trimmed)) {
      throw new BadRequestException(
        'Contribution media must be a private owned upload, not a public /api/media/files URL',
      );
    }
    return this.assertOwnedAttachableMediaUrl(trimmed, submitterUserId);
  }

  /**
   * Ownership proof for attaching media to a user-owned row (cert cards, etc.).
   * Private media: once-valid HMAC (expired OK) + `uid` matching owner.
   * Public `/api/media/files/…` still allowed for non-contribution attach paths.
   */
  async assertOwnedAttachableMediaUrl(
    rawUrl: string,
    ownerUserId: string,
  ): Promise<string> {
    const trimmed = String(rawUrl ?? '').trim();
    if (!trimmed) {
      throw new BadRequestException('Invalid media URL');
    }
    const publicName = this.extractPublicMediaName(trimmed);
    if (publicName) {
      return publicMediaCanonicalPath(publicName);
    }
    const privateName = extractPrivateMediaName(trimmed);
    if (!privateName) {
      throw new BadRequestException('Invalid media URL');
    }
    if (await this.isChatScopedPrivateMedia(privateName)) {
      throw new BadRequestException(
        'Chat media cannot be attached to this resource',
      );
    }
    let exp: string | undefined;
    let sig: string | undefined;
    let uid: string | null = null;
    try {
      const u = /^https?:\/\//i.test(trimmed)
        ? new URL(trimmed)
        : new URL(trimmed, 'http://local.invalid');
      exp = u.searchParams.get('exp') ?? undefined;
      sig = u.searchParams.get('sig') ?? undefined;
      uid = extractPrivateMediaOwnerUserId(trimmed);
    } catch {
      throw new BadRequestException('Invalid media URL');
    }
    if (
      !verifyPrivateMediaSignatureAllowExpired(
        privateName,
        exp,
        sig,
        this.signingSecret,
        null,
        uid,
      )
    ) {
      throw new BadRequestException(
        'Private media requires a valid signed URL with owner claim',
      );
    }
    if (!uid || uid !== ownerUserId) {
      throw new ForbiddenException(
        'Private media must be owned by the attaching user',
      );
    }
    return privateMediaCanonicalPath(privateName);
  }

  /**
   * Persist Dive Editor / image-processing output under the shared media root
   * (UUID.jpg) so any pod can serve it when `uploads` is a shared volume.
   */
  async saveProcessedImage(
    buffer: Buffer,
  ): Promise<{ path: string; url: string; filePath: string; filename: string }> {
    return this.save(buffer, 'result.jpg', {
      maxBytes: MAX_PROCESSED_IMAGE_BYTES,
    });
  }

  /**
   * Public media read. Registered legacy partner proofs are not served here —
   * admins use `getPrivatePartnerProofInfo` (private dir or legacy fallback).
   *
   * Migrate-on-read: legacy flat UUID files are moved into `s/` on first
   * successful resolve so subsequent GETs require a valid signature even when
   * MEDIA_PUBLIC_REQUIRE_SIGNATURE is forced off (closes the unsigned flat gap).
   */
  async getFileInfo(
    stored: string,
    opts?: { allowRegisteredProof?: boolean },
  ): Promise<{ filePath: string; mime: string; size: number }> {
    const name = this.safeName(stored);
    if (
      !opts?.allowRegisteredProof &&
      (await this.isRegisteredLegacyPartnerProof(name))
    ) {
      throw new NotFoundException('Not found');
    }
    const ext = path.extname(name).toLowerCase();
    // Signed-only subtree first.
    try {
      const fp = path.join(this.signedPublicDir, name);
      const fileReal = await this.assertInsideRoot(this.signedPublicDir, fp);
      const stat = await fs.stat(fileReal);
      if (stat.isFile()) {
        return { filePath: fileReal, mime: this.mimeForExt(ext), size: stat.size };
      }
    } catch {
      // try legacy flat
    }
    // Legacy flat UUID — migrate into s/ then serve from signed-only tree.
    try {
      const fp = path.join(this.dir, name);
      const fileReal = await this.assertInsideRoot(this.dir, fp);
      // Do not treat the `s/` directory entry as a flat media file.
      if (fileReal === this.signedPublicDir) {
        throw new NotFoundException('Not found');
      }
      const stat = await fs.stat(fileReal);
      if (!stat.isFile()) {
        throw new NotFoundException('Not found');
      }
      const migrated = await this.migrateFlatPublicToSignedOnly(name, fileReal);
      return {
        filePath: migrated,
        mime: this.mimeForExt(ext),
        size: stat.size,
      };
    } catch (e) {
      if (e instanceof NotFoundException) throw e;
    }
    throw new NotFoundException('Not found');
  }

  /**
   * Best-effort rename of a legacy flat public file into `uploads/media/s/`.
   * Returns the path to serve (signed-only on success, original flat on failure).
   */
  private async migrateFlatPublicToSignedOnly(
    name: string,
    flatReal: string,
  ): Promise<string> {
    const dest = path.join(this.signedPublicDir, name);
    try {
      await fs.mkdir(this.signedPublicDir, { recursive: true });
      const destReal = await this.assertInsideRoot(this.signedPublicDir, dest);
      try {
        const existing = await fs.stat(destReal);
        if (existing.isFile() && existing.size > 0) {
          // Already in s/ — drop the flat duplicate.
          await fs.unlink(flatReal).catch(() => undefined);
          return destReal;
        }
      } catch {
        // dest missing — rename
      }
      await fs.rename(flatReal, destReal);
      return destReal;
    } catch {
      // Cross-device / race: fall back to serving flat this once.
      return flatReal;
    }
  }

  /**
   * Private user-media read (avatars / chat). Caller must verify signature first.
   */
  async getPrivateUserMediaInfo(
    stored: string,
  ): Promise<{ filePath: string; mime: string; size: number }> {
    const name = this.safeName(stored);
    const ext = path.extname(name).toLowerCase();
    for (const root of [this.chatPrivateDir, this.privateUserMediaDir]) {
      try {
        const fp = path.join(root, name);
        const fileReal = await this.assertInsideRoot(root, fp);
        const stat = await fs.stat(fileReal);
        if (!stat.isFile()) continue;
        return { filePath: fileReal, mime: this.mimeForExt(ext), size: stat.size };
      } catch {
        // try next root
      }
    }
    throw new NotFoundException('Not found');
  }

  /**
   * Admin proof read: private tree first, then legacy public-media proofs that
   * are still referenced on verification requests (and blocked from public GET).
   */
  async getPrivatePartnerProofInfo(
    stored: string,
  ): Promise<{ filePath: string; mime: string; size: number }> {
    const name = this.safeProofName(stored);
    const fp = path.join(this.privateProofDir, name);
    try {
      const fileReal = await this.assertInsideRoot(this.privateProofDir, fp);
      const ext = path.extname(name).toLowerCase();
      const stat = await fs.stat(fileReal);
      if (!stat.isFile()) {
        throw new NotFoundException('Not found');
      }
      return { filePath: fileReal, mime: this.mimeForExt(ext), size: stat.size };
    } catch (e) {
      if (!(e instanceof NotFoundException)) {
        // fall through to legacy lookup
      }
    }
    if (await this.isRegisteredLegacyPartnerProof(name)) {
      return this.getFileInfo(name, { allowRegisteredProof: true });
    }
    throw new NotFoundException('Not found');
  }

  async getFileStream(
    stored: string,
  ): Promise<{ stream: import('fs').ReadStream; mime: string }> {
    const { filePath, mime } = await this.getFileInfo(stored);
    return { stream: createReadStream(filePath), mime };
  }
}
