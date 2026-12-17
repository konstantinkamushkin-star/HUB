import {
  BadRequestException,
  Injectable,
  Logger,
  NotFoundException,
  ServiceUnavailableException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { DataSource, In, IsNull, Repository } from 'typeorm';
import * as bcrypt from 'bcryptjs';
import { User } from './entities/user.entity';
import { FeedPost } from '../feed/entities/feed-post.entity';
import { FeedPostComment } from '../feed/entities/feed-post-comment.entity';
import { DiveLogEntity } from '../dive-logs/entities/dive-log.entity';
import { ChatMessageEntity } from '../chat/entities/chat-message.entity';
import { UserCertificationEntity } from '../certifications/entities/user-certification.entity';
import { ReviewEntity } from '../reviews/entities/review.entity';
import { DiveLogModerationStatus, FeedPostStatus, UserAccountStatus } from '../common/statuses';
import { AuditLogService } from '../admin/audit-log.service';
import { DeleteMyAccountDto } from './dto/delete-my-account.dto';
import { UserPushDevice } from '../push/entities/user-push-device.entity';
import { BuddySearchService } from '../buddy-search/buddy-search.service';
import { FriendsService } from '../friends/friends.service';
import { MailService } from '../mail/mail.service';
import { LocationService } from '../location/location.service';
import { MediaService } from '../media/media.service';
import { AuthService } from '../auth/auth.service';
import { RuAccountService } from '../ru-accounts/ru-account.service';
import {
  generatePasswordResetCode,
  hashPasswordResetCode,
  normalizePasswordResetCode,
  passwordResetCodeMatches,
} from '../auth/auth-password.util';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import type { UserSecretFields } from '../auth/auth.service';
import { withSignedAvatar } from '../media/sign-avatar-url';
import { privacyAllows } from '../common/diver-profile.util';

type PublicUserProfile = {
  id: string;
  email: string;
  firstName: string | null;
  lastName: string | null;
  avatarUrl: string | null;
  role: string;
  bio: string | null;
  countryCode: string | null;
  totalDives: number;
  createdAt: Date;
  updatedAt: Date;
};

function maskEmail(email: string): string {
  const normalized = email.trim().toLowerCase();
  const [local, domain] = normalized.split('@');
  if (!local || !domain) {
    return 'hidden@users.divehub';
  }
  if (local.length <= 2) {
    return `${local[0] ?? '*'}*@${domain}`;
  }
  return `${local[0]}***${local[local.length - 1]}@${domain}`;
}

function toPublicUser(
  user: User,
  mediaSecret?: string,
  opts?: { isSelf?: boolean },
): PublicUserProfile {
  const isSelf = opts?.isSelf === true;
  // Non-self: honor diver privacy toggles (same defaults as profile summary).
  const showDives = isSelf || privacyAllows(user, 'showNumberOfDives', true);
  const showContact = isSelf || privacyAllows(user, 'showContactOptions', false);
  const showPhoto = isSelf || privacyAllows(user, 'showProfilePhoto', true);
  const showLocation = isSelf || privacyAllows(user, 'showLocation', true);
  const profile: PublicUserProfile = {
    id: user.id,
    email: showContact ? maskEmail(user.email) : 'hidden@users.divehub',
    firstName: user.firstName ?? null,
    lastName: user.lastName ?? null,
    avatarUrl: showPhoto ? user.avatarUrl ?? null : null,
    role: user.role,
    bio: user.bio ?? null,
    countryCode: showLocation ? user.countryCode ?? null : null,
    totalDives: showDives ? user.totalDives ?? 0 : 0,
    createdAt: user.createdAt,
    updatedAt: user.updatedAt,
  };
  return mediaSecret ? withSignedAvatar(profile, mediaSecret) : profile;
}

/** Friend-search hit: names stay visible (showInFriendSearch), bio/dives/email gated. */
function toFriendSearchUser(
  user: User,
  opts: { revealPrivate: boolean },
  mediaSecret?: string,
): PublicUserProfile {
  if (opts.revealPrivate || user.publicProfile) {
    // Friend / public profile still must honor showNumberOfDives / contact / photo.
    return toPublicUser(user, mediaSecret, { isSelf: false });
  }
  // Names stay for showInFriendSearch discoverability; photo still honors
  // showProfilePhoto (default allow). Location honors showLocation.
  const showPhoto = privacyAllows(user, 'showProfilePhoto', true);
  const showLocation = privacyAllows(user, 'showLocation', true);
  const profile: PublicUserProfile = {
    id: user.id,
    email: 'hidden@users.divehub',
    firstName: user.firstName ?? null,
    lastName: user.lastName ?? null,
    avatarUrl: showPhoto ? user.avatarUrl ?? null : null,
    role: user.role,
    bio: null,
    countryCode: showLocation ? user.countryCode ?? null : null,
    totalDives: 0,
    createdAt: user.createdAt,
    updatedAt: user.updatedAt,
  };
  return mediaSecret ? withSignedAvatar(profile, mediaSecret) : profile;
}

function toExportableUser(
  user: User,
): Omit<User, UserSecretFields> {
  const {
    password: _p,
    adminTotpSecret: _totp,
    passwordResetCode: _prc,
    passwordResetExpires: _pre,
    emailChangeCode: _ecc,
    emailChangeExpires: _ece,
    oauthLinkCode: _olc,
    oauthLinkExpires: _ole,
    oauthLinkProvider: _olp,
    oauthLinkSub: _ols,
    accountDeleteCode: _adc,
    accountDeleteExpires: _ade,
    ...rest
  } = user;
  return rest;
}

@Injectable()
export class UsersService {
  private readonly logger = new Logger(UsersService.name);
  /** Fresh incomplete signup (OAuth orphan / abandoned register) — safe to wipe on cancel. */
  private static readonly ABORT_FRESH_MAX_AGE_MS = 24 * 60 * 60 * 1000;

  constructor(
    @InjectRepository(User)
    private readonly userRepository: Repository<User>,
    @InjectRepository(FeedPost)
    private readonly postsRepo: Repository<FeedPost>,
    @InjectRepository(FeedPostComment)
    private readonly commentsRepo: Repository<FeedPostComment>,
    @InjectRepository(DiveLogEntity)
    private readonly logsRepo: Repository<DiveLogEntity>,
    @InjectRepository(UserPushDevice)
    private readonly pushDevicesRepo: Repository<UserPushDevice>,
    @InjectRepository(ChatMessageEntity)
    private readonly chatMessagesRepo: Repository<ChatMessageEntity>,
    @InjectRepository(UserCertificationEntity)
    private readonly certificationsRepo: Repository<UserCertificationEntity>,
    @InjectRepository(ReviewEntity)
    private readonly reviewsRepo: Repository<ReviewEntity>,
    private readonly dataSource: DataSource,
    private readonly auditLogService: AuditLogService,
    private readonly buddySearchService: BuddySearchService,
    private readonly friendsService: FriendsService,
    private readonly mailService: MailService,
    private readonly configService: ConfigService,
    private readonly locationService: LocationService,
    private readonly mediaService: MediaService,
    private readonly authService: AuthService,
    private readonly ruAccounts: RuAccountService,
  ) {}

  private mediaSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  private otpPepper(): string {
    return resolveJwtSecret(this.configService);
  }

  private async safeWriteAudit(input: Parameters<AuditLogService['write']>[0]) {
    try {
      await this.auditLogService.write(input);
    } catch {
      // GDPR action should not fail due to audit storage issues.
    }
  }

  async search(currentUserId: string, query: string) {
    const q = query?.trim() ?? '';
    if (q.length < 2) {
      return [];
    }

    const friendIds = new Set(
      await this.friendsService.listFriendUserIds(currentUserId),
    );

    // Email-shaped queries: exact match only, and only if already friends.
    // Registered non-friends and unknown emails both return [] (no existence oracle).
    if (q.includes('@')) {
      const email = q.toLowerCase();
      const hit = await this.ruAccounts.findUserByEmail(email);
      if (
        !hit ||
        hit.accountStatus !== UserAccountStatus.ACTIVE ||
        hit.id === currentUserId ||
        !friendIds.has(hit.id)
      ) {
        return [];
      }
      return [
        toFriendSearchUser(hit, { revealPrivate: true }, this.mediaSecret()),
      ];
    }

    const pattern = `%${q}%`;

    // Name discovery only — never LIKE on email (that was an existence oracle).
    const rows = await this.userRepository
      .createQueryBuilder('u')
      .where('u.id != :me', { me: currentUserId })
      .andWhere('u.accountStatus = :active', { active: UserAccountStatus.ACTIVE })
      .andWhere('u.show_in_friend_search = true')
      .andWhere(
        '(LOWER(u."firstName") LIKE LOWER(:p) OR LOWER(u."lastName") LIKE LOWER(:p) OR LOWER(CONCAT(u."firstName", \' \', u."lastName")) LIKE LOWER(:p))',
        { p: pattern },
      )
      .take(50)
      .getMany();

    const ruIds = await this.ruAccounts.searchIdsByName(pattern);
    const have = new Set(rows.map((row) => row.id));
    const extraIds = ruIds.filter((id) => id !== currentUserId && !have.has(id));
    if (extraIds.length > 0) {
      const extra = await this.userRepository.find({
        where: {
          id: In(extraIds),
          accountStatus: UserAccountStatus.ACTIVE,
          showInFriendSearch: true,
        },
      });
      rows.push(...extra);
    }

    const secret = this.mediaSecret();
    return rows.map((u) =>
      toFriendSearchUser(u, { revealPrivate: friendIds.has(u.id) }, secret),
    );
  }

  /**
   * Privacy-aware profile fetch (aligned with GET :id/summary).
   * Self, friends, or publicProfile → full public DTO; otherwise a minimal stub
   * so clients cannot scrape bio / dives / email of private accounts.
   */
  /** On-read: move legacy public avatar files into private user-media. */
  private async migrateAvatarIfNeeded(user: User): Promise<User> {
    const raw = user.avatarUrl?.trim();
    if (!raw || raw.startsWith('preset:')) return user;
    const next = await this.mediaService.ensurePrivateUserMediaUrl(raw);
    if (!next || next === raw) return user;
    user.avatarUrl = next;
    await this.ruAccounts.patchAvatar(user.id, next);
    await this.userRepository.update(user.id, {
      avatarUrl: this.ruAccounts.nlAvatarColumnValue(user, next),
    });
    return user;
  }

  /** Admin list / other callers: same on-read migrate as findById. */
  async migrateLegacyAvatarIfNeeded(user: User): Promise<User> {
    return this.migrateAvatarIfNeeded(user);
  }

  async findById(id: string, viewerId?: string) {
    const user = await this.userRepository.findOne({
      where: { id, accountStatus: UserAccountStatus.ACTIVE },
    });
    if (!user) {
      throw new NotFoundException('User not found');
    }
    await this.migrateAvatarIfNeeded(user);
    const isSelf = !!viewerId && viewerId === id;
    const secret = this.mediaSecret();
    if (isSelf) {
      return toPublicUser(user, secret, { isSelf: true });
    }
    if (user.publicProfile) {
      return toPublicUser(user, secret, { isSelf: false });
    }
    if (viewerId) {
      const friendIds = await this.friendsService.listFriendUserIds(viewerId);
      if (friendIds.includes(id)) {
        return toPublicUser(user, secret, { isSelf: false });
      }
    }
    return withSignedAvatar(
      {
        id: user.id,
        email: 'hidden@users.divehub',
        firstName: null,
        lastName: null,
        avatarUrl: null,
        role: user.role,
        bio: null,
        countryCode: null,
        totalDives: 0,
        createdAt: user.createdAt,
        updatedAt: user.updatedAt,
      } satisfies PublicUserProfile,
      secret,
    );
  }

  async exportMyData(
    userId: string,
    actor?: { ip?: string | null; userAgent?: string | null; correlationId?: string | null },
  ) {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }

    // RU vault is source of truth for PII — hydrate before export.
    if (user.dataRegion === 'ru' && this.ruAccounts.enabled) {
      await this.ruAccounts.hydrate(user);
    }

    const [
      posts,
      comments,
      diveLogs,
      certifications,
      pushDevices,
      chatMessages,
      reviews,
      bookings,
    ] = await Promise.all([
      this.postsRepo.find({
        where: { userId, deletedAt: IsNull() },
        order: { createdAt: 'DESC' },
      }),
      this.commentsRepo.find({
        where: { userId, deletedAt: IsNull() },
        order: { createdAt: 'DESC' },
      }),
      this.logsRepo.find({
        where: { userId, deletedAt: IsNull() },
        order: { date: 'DESC' },
      }),
      this.certificationsRepo.find({
        where: { userId },
        order: { createdAt: 'DESC' },
      }),
      this.pushDevicesRepo.find({
        where: { userId },
        order: { updatedAt: 'DESC' },
      }),
      this.chatMessagesRepo.find({
        where: { senderId: userId },
        order: { createdAt: 'DESC' },
        take: 500,
      }),
      this.reviewsRepo.find({
        where: { userId },
        order: { createdAt: 'DESC' },
      }),
      this.dataSource.query(
        `
          SELECT id, dive_center_id, dive_site_id, instructor_id, service_id,
                 status, date, date_end, participants, created_at, updated_at
          FROM bookings
          WHERE user_id = $1::uuid
          ORDER BY created_at DESC
          LIMIT 500
        `,
        [userId],
      ) as Promise<Record<string, unknown>[]>,
    ]);

    const vaultPayload =
      user.dataRegion === 'ru' && this.ruAccounts.enabled
        ? await this.ruAccounts.getPayload(userId)
        : null;

    const payload = {
      generatedAt: new Date().toISOString(),
      scopeNote:
        'Account DSAR export: profile, non-deleted posts/comments/dive logs, reviews, bookings (up to 500), certifications, push devices (masked tokens), and up to 500 chat messages you sent.',
      user: toExportableUser(user),
      ...(vaultPayload
        ? { ruAccountVault: { dataRegion: 'ru', payload: vaultPayload } }
        : {}),
      stats: {
        posts: posts.length,
        comments: comments.length,
        diveLogs: diveLogs.length,
        reviews: reviews.length,
        bookings: bookings.length,
        certifications: certifications.length,
        pushDevices: pushDevices.length,
        chatMessagesExported: chatMessages.length,
      },
      data: {
        posts,
        comments,
        diveLogs,
        reviews,
        bookings,
        certifications,
        pushDevices: pushDevices.map((d) => ({
          id: d.id,
          platform: d.platform,
          tokenMasked: d.token ? `${d.token.slice(0, 8)}…` : null,
          updatedAt: d.updatedAt,
          createdAt: d.createdAt,
        })),
        chatMessages,
      },
    };

    await this.safeWriteAudit({
      adminId: null,
      action: 'user.gdpr.export_data',
      targetType: 'user',
      targetId: userId,
      after: { stats: payload.stats },
      ip: actor?.ip ?? null,
      device: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });

    return payload;
  }

  async deleteMyAccount(
    userId: string,
    dto: DeleteMyAccountDto,
    actor?: {
      deleteConfirmHeader?: string | null;
      ip?: string | null;
      userAgent?: string | null;
      correlationId?: string | null;
    },
  ) {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }

    const confirmation = dto.confirmation?.trim().toUpperCase();
    if (confirmation !== 'DELETE') {
      throw new BadRequestException('Deletion confirmation must be "DELETE"');
    }
    if ((actor?.deleteConfirmHeader ?? '').trim().toLowerCase() !== 'true') {
      throw new BadRequestException('x-account-delete-confirm header must be "true"');
    }

    const currentPassword = dto.currentPassword?.trim() ?? '';
    const emailCode = dto.emailCode?.trim() ?? '';

    // Re-check under FOR UPDATE and consume email OTP so concurrent deletes
    // cannot reuse the same code after the first succeeds.
    const locked = await this.userRepository.manager.transaction(async (em) => {
      const row = await em.findOne(User, {
        where: { id: userId },
        lock: { mode: 'pessimistic_write' },
      });
      if (!row) {
        throw new NotFoundException('User not found');
      }
      // RU password/OTP live only in the vault — force hydrate inside the txn
      // so re-auth does not depend solely on afterLoad timing.
      if (row.dataRegion === 'ru' && this.ruAccounts.enabled) {
        await this.ruAccounts.hydrate(row);
      }
      let hasStrongReauth = false;
      if (currentPassword) {
        try {
          hasStrongReauth = await bcrypt.compare(
            currentPassword,
            row.password ?? '',
          );
        } catch {
          hasStrongReauth = false;
        }
      }
      if (!hasStrongReauth && emailCode) {
        const codeNorm = normalizePasswordResetCode(emailCode);
        hasStrongReauth =
          passwordResetCodeMatches(
            codeNorm,
            row.accountDeleteCode,
            this.otpPepper(),
          ) &&
          !!row.accountDeleteExpires &&
          row.accountDeleteExpires >= new Date();
        if (hasStrongReauth) {
          row.accountDeleteCode = null;
          row.accountDeleteExpires = null;
          await em.save(row);
        }
      }
      // Stolen access token alone must not delete — require password or email OTP.
      if (!hasStrongReauth) {
        throw new UnauthorizedException(
          'Re-auth required: provide currentPassword or emailCode from POST /users/me/delete/send-code',
        );
      }
      return row;
    });

    return this.anonymizeAccount(locked, actor);
  }

  /** Email OTP for account deletion (OAuth-only / forgotten password). */
  async sendAccountDeleteCode(userId: string): Promise<{
    message: string;
    emailCode?: string;
    note?: string;
  }> {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }
    if (user.accountStatus === UserAccountStatus.DELETED || user.deletedAt) {
      throw new BadRequestException('Account already deleted');
    }
    if (user.dataRegion === 'ru' && this.ruAccounts.enabled) {
      await this.ruAccounts.hydrate(user);
    }
    const toEmail = (user.email ?? '').trim();
    if (!toEmail) {
      throw new BadRequestException('Account has no email for deletion OTP');
    }

    const code = generatePasswordResetCode();
    const expiresAt = new Date();
    expiresAt.setMinutes(expiresAt.getMinutes() + 15);

    const smtpConfigured = this.mailService.isSmtpConfigured();
    const isDevelopment =
      this.configService.get<string>('NODE_ENV') === 'development';

    if (!smtpConfigured && !isDevelopment) {
      throw new ServiceUnavailableException(
        'Unable to send email right now. Try again later.',
      );
    }

    let sent = false;
    if (smtpConfigured) {
      try {
        sent = await this.mailService.sendSecurityCode({
          to: toEmail,
          code,
          purpose: 'account_delete',
          validMinutes: 15,
        });
      } catch (err) {
        this.logger.error(
          `account delete OTP send failed for ${toEmail}: ${
            err instanceof Error ? err.message : err
          }`,
        );
        sent = false;
      }
      if (!sent) {
        throw new ServiceUnavailableException(
          'Unable to send email right now. Try again later.',
        );
      }
    }

    user.accountDeleteCode = hashPasswordResetCode(code, this.otpPepper());
    user.accountDeleteExpires = expiresAt;
    await this.userRepository.save(user);

    if (isDevelopment && !smtpConfigured) {
      return {
        message: 'If eligible, a deletion confirmation code has been sent.',
        emailCode: code,
        note: 'SMTP not configured - code returned for development purposes only',
      };
    }

    return {
      message: 'If eligible, a deletion confirmation code has been sent.',
    };
  }

  /**
   * Leave incomplete profile onboarding: delete a fresh empty account (typical OAuth
   * orphan), otherwise no-op so the client can simply sign out and use email/password.
   * Never deletes accounts with completed onboarding or existing content.
   */
  async abortIncompleteSignup(
    userId: string,
    actor?: {
      ip?: string | null;
      userAgent?: string | null;
      correlationId?: string | null;
    },
  ): Promise<{ ok: true; deleted: boolean }> {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }

    const profile = user.diverProfile;
    const onboardingDone =
      !!profile &&
      typeof profile === 'object' &&
      !Array.isArray(profile) &&
      (profile as Record<string, unknown>).onboardingCompleted === true;
    if (onboardingDone) {
      throw new BadRequestException('Profile onboarding already completed');
    }

    if (user.accountStatus === UserAccountStatus.DELETED) {
      return { ok: true, deleted: true };
    }

    const ageMs = Date.now() - new Date(user.createdAt).getTime();
    const isFresh = Number.isFinite(ageMs) && ageMs >= 0 && ageMs <= UsersService.ABORT_FRESH_MAX_AGE_MS;
    if (!isFresh) {
      return { ok: true, deleted: false };
    }

    const [posts, logs] = await Promise.all([
      this.postsRepo.count({ where: { userId } }),
      this.logsRepo.count({ where: { userId } }),
    ]);
    if (posts > 0 || logs > 0) {
      return { ok: true, deleted: false };
    }

    await this.anonymizeAccount(user, {
      ...actor,
      deleteConfirmHeader: 'true',
    });
    return { ok: true, deleted: true };
  }

  /**
   * Full GDPR scrub (self-delete + admin compliance delete_data).
   * Public so AdminComplianceService can reuse the same path.
   *
   * Limits (documented for ops / DSAR):
   * - Chat: only messages *sent by* the user are body-scrubbed; counterparties
   *   retain their own messages (thread integrity).
   * - Bookings/trips: strips email/phone on participant seats tied to the user
   *   or on bookings they own (fail-closed — delete does not succeed if scrub
   *   fails); operational booking rows remain for partners.
   * - Disk media: best-effort unlink of UUID files under uploads/media referenced
   *   by this user's avatar/posts/logs/chat attachments + partner proofs tied
   *   to prior contactEmail; no multi-region GC, no shared-file refcounting,
   *   CDN/object-store copies (if any) are out of band.
   * - Analytics: `analytics_events.userId` nulled for this user (event rows kept
   *   for aggregate product metrics). Audit / mail logs / Stripe may retain
   *   residual identifiers under legal retention.
   */
  async anonymizeAccount(
    user: User,
    actor?: {
      deleteConfirmHeader?: string | null;
      ip?: string | null;
      userAgent?: string | null;
      correlationId?: string | null;
    },
  ) {
    const userId = user.id;
    if (user.accountStatus === UserAccountStatus.DELETED) {
      // Re-attempt booking/trip PII scrub so a prior fail-closed delete can be
      // completed by ops retry without claiming success while seats still hold contacts.
      const priorEmail = (user.email ?? '').trim().toLowerCase();
      await this.scrubBookingParticipantContacts(userId, priorEmail);
      await this.scrubOwnedBookingNotes(userId);
      await this.scrubSupportTicketsForUser(userId, priorEmail);
      await this.scrubAnalyticsUserId(userId);
      await this.scrubReviewsForUser(userId);
      await this.scrubLocationForUser(userId);
      // priorEmail is already anonymized on deleted rows — document scrub is
      // idempotent; proof disk unlink needs the URLs still in documents.
      const proofUrls = await this.collectPartnerProofUrlsForEmail(priorEmail);
      if (proofUrls.length) {
        try {
          await this.mediaService.bestEffortUnlinkPublicUrls(proofUrls, {
            includePrivate: true,
          });
        } catch (e) {
          this.logger.warn(`GDPR proof unlink retry failed for ${userId}: ${e}`);
        }
      }
      await this.scrubPartnerProofDocumentsForEmail(priorEmail);
      if (user.dataRegion === 'ru' && this.ruAccounts.enabled) {
        try {
          await this.ruAccounts.delete(userId);
        } catch (e) {
          this.logger.warn(`GDPR RU vault retry delete failed for ${userId}: ${e}`);
        }
      }
      return { ok: true, alreadyDeleted: true };
    }

    const deletedAt = new Date();
    const deletedAtStamp = deletedAt.getTime();
    // RU vault may hold the only copy of email/avatar — resolve before scrub.
    if (user.dataRegion === 'ru' && this.ruAccounts.enabled) {
      await this.ruAccounts.hydrate(user);
    }
    const priorAvatarUrl = user.avatarUrl ?? null;
    // Capture before anonymize overwrite — co-guest seats may store email without userId.
    const priorEmail = (user.email ?? '').trim().toLowerCase();

    // Collect media URLs before scrubbing rows (best-effort disk cleanup).
    const [postsMedia, logsMedia, chatMedia, certMedia] = await Promise.all([
      this.postsRepo.find({
        where: { userId },
        select: ['id', 'photos', 'videos'],
      }),
      this.logsRepo.find({
        where: { userId },
        select: ['id', 'photoUrls', 'videoUrls'],
      }),
      this.chatMessagesRepo.find({
        where: { senderId: userId },
        select: ['id', 'attachments'],
      }),
      this.certificationsRepo.find({
        where: { userId },
        select: ['id', 'cardImageUrl'],
      }),
    ]);
    const mediaUrls: Array<string | null | undefined> = [priorAvatarUrl];
    for (const p of postsMedia) {
      mediaUrls.push(...(p.photos ?? []), ...(p.videos ?? []));
    }
    for (const l of logsMedia) {
      mediaUrls.push(...(l.photoUrls ?? []), ...(l.videoUrls ?? []));
    }
    for (const m of chatMedia) {
      for (const a of m.attachments ?? []) {
        if (a?.url) mediaUrls.push(a.url);
        if (a?.thumbnailURL) mediaUrls.push(a.thumbnailURL);
      }
    }
    for (const c of certMedia) {
      if (c.cardImageUrl) mediaUrls.push(c.cardImageUrl);
    }

    user.accountStatus = UserAccountStatus.DELETED;
    user.deletedAt = deletedAt;
    user.email = `deleted+${deletedAtStamp}.${user.id}@divehub.local`;
    user.firstName = 'Deleted';
    user.lastName = 'User';
    user.avatarUrl = null;
    user.phone = null;
    user.dateOfBirth = null;
    user.bio = null;
    user.diverProfile = null;
    user.countryCode = null;
    user.shareLocation = false;
    user.showInFriendSearch = false;
    user.publicProfile = false;
    user.shareLogbook = false;
    user.emailVerified = false;
    user.phoneVerified = false;
    user.passwordResetCode = null;
    user.passwordResetExpires = null;
    user.pendingEmail = null;
    user.emailChangeCode = null;
    user.emailChangeExpires = null;
    user.oauthLinkCode = null;
    user.oauthLinkExpires = null;
    user.oauthLinkProvider = null;
    user.oauthLinkSub = null;
    user.accountDeleteCode = null;
    user.accountDeleteExpires = null;
    user.appleSub = null;
    user.googleSub = null;
    user.password = await bcrypt.hash(`deleted:${user.id}:${deletedAtStamp}`, 10);

    await this.userRepository.save(user);
    await this.buddySearchService.closeForUser(userId);

    // Fail-closed: precise coordinates must not survive a successful DSAR wipe.
    await this.scrubLocationForUser(userId);

    await Promise.all([
      this.postsRepo
        .createQueryBuilder()
        .update(FeedPost)
        .set({
          content: null,
          photos: [],
          videos: [],
          moderationStatus: FeedPostStatus.REMOVED,
          deletedAt,
        })
        .where('userId = :userId', { userId })
        .execute(),
      this.commentsRepo
        .createQueryBuilder()
        .update(FeedPostComment)
        .set({
          content: '[deleted]',
          moderationStatus: FeedPostStatus.REMOVED,
          deletedAt,
        })
        .where('userId = :userId', { userId })
        .execute(),
      this.logsRepo
        .createQueryBuilder()
        .update(DiveLogEntity)
        .set({
          notes: null,
          photoUrls: [],
          videoUrls: [],
          fishSpecies: [],
          moderationStatus: DiveLogModerationStatus.REMOVED,
          deletedAt,
          isPublished: false,
        })
        .where('userId = :userId', { userId })
        .execute(),
      this.pushDevicesRepo
        .createQueryBuilder()
        .delete()
        .from(UserPushDevice)
        .where('userId = :userId', { userId })
        .execute(),
      this.chatMessagesRepo
        .createQueryBuilder()
        .update(ChatMessageEntity)
        .set({
          content: '[deleted]',
          attachments: null,
        })
        .where('senderId = :userId', { userId })
        .execute(),
      // Cert card images are private media — scrub rows + unlink (was a GDPR gap).
      this.certificationsRepo.delete({ userId }),
    ]);

    await this.scrubBookingParticipantContacts(userId, priorEmail);
    await this.scrubOwnedBookingNotes(userId);
    await this.scrubSupportTicketsForUser(userId, priorEmail);
    await this.scrubAnalyticsUserId(userId);
    await this.scrubReviewsForUser(userId);
    // Collect proof URLs before scrubbing JSON so unlink can retry if FS fails.
    const proofUrls = await this.collectPartnerProofUrlsForEmail(priorEmail);
    mediaUrls.push(...proofUrls);

    try {
      await this.authService.revokeAllRefreshTokensForUser(userId);
      this.authService.emitSessionInvalidate(userId);
    } catch (e) {
      this.logger.warn(`GDPR session invalidate failed for ${userId}: ${e}`);
    }

    try {
      // Owner wipe may remove private avatars/certs/chat/partner proofs;
      // dive-log/feed deletes must not (default includePrivate=false).
      await this.mediaService.bestEffortUnlinkPublicUrls(mediaUrls, {
        includePrivate: true,
      });
    } catch (e) {
      this.logger.warn(`GDPR media unlink failed for ${userId}: ${e}`);
    }

    // Scrub verification documents after unlink attempt (URLs already collected).
    await this.scrubPartnerProofDocumentsForEmail(priorEmail);

    // Fail-closed for RU vault: DSAR delete must not leave PII on the Moscow DB.
    if (user.dataRegion === 'ru' && this.ruAccounts.enabled) {
      try {
        await this.ruAccounts.delete(userId);
      } catch (e) {
        this.logger.error(`GDPR RU vault delete failed for ${userId}: ${e}`);
        throw new ServiceUnavailableException(
          'Unable to purge Russian account vault; retry deletion',
        );
      }
    }

    const payload = {
      ok: true,
      deletedAt: deletedAt.toISOString(),
    };

    await this.safeWriteAudit({
      adminId: null,
      action: 'user.gdpr.delete_account',
      targetType: 'user',
      targetId: userId,
      after: payload,
      ip: actor?.ip ?? null,
      device: actor?.userAgent ?? null,
      correlationId: actor?.correlationId ?? null,
    });

    return payload;
  }

  /**
   * Strip email/phone/name (and similar seat PII) from booking + trip
   * participant JSON for seats owned by or booked by the deleted user. Also
   * matches co-guest seats that stored the user's prior email without a userId
   * link.
   *
   * Fail-closed: non-missing-table errors abort anonymize (no silent success
   * with residual contact PII). Missing table (42P01) is ignored — no seats to scrub.
   */
  private async scrubBookingParticipantContacts(
    userId: string,
    priorEmail?: string | null,
  ): Promise<void> {
    const email = (priorEmail ?? '').trim().toLowerCase();
    const emailUsable =
      email.length > 3 &&
      email.includes('@') &&
      !email.startsWith('deleted+');
    const params = [userId, emailUsable ? email : ''];

    // Bookings the user owns: scrub all seats (they supplied guest contacts).
    // Also scrub seats linked by userId or matching prior email on others' bookings.
    await this.runGdprParticipantScrub(
      'bookings',
      `
        UPDATE bookings
        SET participants = COALESCE((
          SELECT jsonb_agg(
            CASE
              WHEN user_id::text = $1
                OR (elem->>'userId') = $1
                OR (elem->>'user_id') = $1
                OR (
                  $2::text <> ''
                  AND LOWER(COALESCE(elem->>'email', '')) = $2
                )
              THEN (
                (elem - 'email' - 'phoneNumber' - 'phone' - 'certificationLevel'
                  - 'firstName' - 'lastName' - 'fullName')
                || jsonb_build_object('name', '[redacted-gdpr]')
              )
              ELSE elem
            END
          )
          FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) AS elem
        ), '[]'::jsonb),
            updated_at = NOW()
        WHERE user_id = $1::text::uuid
           OR EXISTS (
             SELECT 1
             FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) e
             WHERE e->>'userId' = $1
                OR e->>'user_id' = $1
                OR (
                  $2::text <> ''
                  AND LOWER(COALESCE(e->>'email', '')) = $2
                )
           )
        `,
      params,
    );

    await this.runGdprParticipantScrub(
      'trips',
      `
        UPDATE trips
        SET participants = COALESCE((
          SELECT jsonb_agg(
            CASE
              WHEN (elem->>'userId') = $1
                OR (elem->>'user_id') = $1
                OR (
                  $2::text <> ''
                  AND LOWER(COALESCE(elem->>'email', '')) = $2
                )
              THEN (
                (elem - 'email' - 'phoneNumber' - 'phone' - 'certificationLevel'
                  - 'firstName' - 'lastName' - 'fullName')
                || jsonb_build_object('name', '[redacted-gdpr]')
              )
              ELSE elem
            END
          )
          FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) AS elem
        ), '[]'::jsonb)
        WHERE EXISTS (
          SELECT 1
          FROM jsonb_array_elements(COALESCE(participants, '[]'::jsonb)) e
          WHERE e->>'userId' = $1
             OR e->>'user_id' = $1
             OR (
               $2::text <> ''
               AND LOWER(COALESCE(e->>'email', '')) = $2
             )
        )
        `,
      params,
    );
  }

  /**
   * Booking notes often hold phones / medical / pi_ refs. Participant scrub
   * alone left them readable after account delete.
   */
  private async scrubOwnedBookingNotes(userId: string): Promise<void> {
    try {
      await this.dataSource.query(
        `
        UPDATE bookings
        SET notes = CASE
              WHEN notes IS NULL OR BTRIM(notes) = '' THEN notes
              ELSE '[redacted-gdpr]'
            END,
            updated_at = NOW()
        WHERE user_id = $1::uuid
          AND notes IS NOT NULL
          AND BTRIM(notes) <> ''
          AND notes <> '[redacted-gdpr]'
        `,
        [userId],
      );
    } catch (e: unknown) {
      const code =
        e && typeof e === 'object' && 'code' in e
          ? String((e as { code?: unknown }).code)
          : '';
      if (code === '42P01') {
        this.logger.warn('GDPR booking-notes scrub skipped (table missing)');
        return;
      }
      this.logger.warn(`GDPR booking-notes scrub failed for ${userId}: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish booking-notes scrub. Retry or contact support.',
      );
    }
  }

  /** Unlink + redact support tickets filed by the deleted user. */
  private async scrubSupportTicketsForUser(
    userId: string,
    priorEmail?: string | null,
  ): Promise<void> {
    const email = (priorEmail ?? '').trim().toLowerCase();
    const emailUsable =
      email.length > 3 &&
      email.includes('@') &&
      !email.startsWith('deleted+');
    try {
      await this.dataSource.query(
        `
        UPDATE admin_support_tickets
        SET reporter_user_id = NULL,
            reporter_email = CASE
              WHEN reporter_email IS NULL THEN NULL
              ELSE 'redacted@divehub.local'
            END,
            subject = CASE
              WHEN subject IS NULL OR BTRIM(subject) = '' THEN subject
              ELSE '[redacted-gdpr]'
            END,
            body = CASE
              WHEN body IS NULL OR BTRIM(body) = '' THEN body
              ELSE '[redacted-gdpr]'
            END,
            resolution_note = CASE
              WHEN resolution_note IS NULL OR BTRIM(resolution_note) = '' THEN resolution_note
              ELSE '[redacted-gdpr]'
            END,
            updated_at = NOW()
        WHERE reporter_user_id = $1::uuid
           OR (
             $2::text <> ''
             AND LOWER(COALESCE(reporter_email, '')) = $2
           )
        `,
        [userId, emailUsable ? email : ''],
      );
    } catch (e: unknown) {
      const code =
        e && typeof e === 'object' && 'code' in e
          ? String((e as { code?: unknown }).code)
          : '';
      if (code === '42P01') {
        this.logger.warn('GDPR support-ticket scrub skipped (table missing)');
        return;
      }
      this.logger.warn(`GDPR support-ticket scrub failed for ${userId}: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish support-ticket scrub. Retry or contact support.',
      );
    }
  }

  /** Null analytics_events.userId for DSAR delete (keep aggregate rows). */
  private async scrubAnalyticsUserId(userId: string): Promise<void> {
    try {
      await this.dataSource.query(
        `UPDATE analytics_events SET "userId" = NULL WHERE "userId" = $1::uuid`,
        [userId],
      );
    } catch (e: unknown) {
      const code =
        e && typeof e === 'object' && 'code' in e
          ? String((e as { code?: unknown }).code)
          : '';
      if (code === '42P01') {
        this.logger.warn('GDPR analytics scrub skipped (table missing)');
        return;
      }
      this.logger.warn(`GDPR analytics userId scrub failed for ${userId}: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish analytics scrub. Retry or contact support.',
      );
    }
  }

  /** Drop live location rows; fail-closed like other GDPR contact scrubs. */
  private async scrubLocationForUser(userId: string): Promise<void> {
    try {
      await this.locationService.clearLocationForUser(userId);
    } catch (e: unknown) {
      this.logger.warn(`GDPR location scrub failed for ${userId}: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish location scrub. Retry or contact support.',
      );
    }
  }

  /**
   * Review bodies often hold free-text PII. Keep the row/rating for aggregate
   * scores, but redact text + categories on DSAR delete (fail-closed).
   */
  private async scrubReviewsForUser(userId: string): Promise<void> {
    try {
      await this.dataSource.query(
        `
        UPDATE reviews
        SET text = '[redacted-gdpr]',
            categories = NULL,
            "updatedAt" = NOW()
        WHERE "userId" = $1::uuid
          AND text <> '[redacted-gdpr]'
        `,
        [userId],
      );
      // Drop scrubbed ratings from public aggregates (parity with listReviews).
      for (const [table, type] of [
        ['dive_sites', 'dive_site'],
        ['dive_centers', 'dive_center'],
        ['shops', 'shop'],
      ] as const) {
        await this.dataSource.query(
          `
          UPDATE ${table} t
          SET
            review_count = COALESCE(sub.cnt, 0),
            average_rating = COALESCE(sub.avg, 0)
          FROM (
            SELECT r."reviewableId" AS id,
                   COUNT(*)::int AS cnt,
                   COALESCE(ROUND(AVG(r.rating)::numeric, 2), 0) AS avg
            FROM reviews r
            WHERE r."reviewableType" = $2
              AND r.text <> '[redacted-gdpr]'
              AND r."reviewableId" IN (
                SELECT DISTINCT "reviewableId"
                FROM reviews
                WHERE "userId" = $1::uuid
                  AND "reviewableType" = $2
              )
            GROUP BY r."reviewableId"
          ) sub
          WHERE t.id = sub.id
          `,
          [userId, type],
        );
        // Targets whose only reviews were scrubbed → zero out.
        await this.dataSource.query(
          `
          UPDATE ${table} t
          SET review_count = 0, average_rating = 0
          WHERE t.id IN (
            SELECT DISTINCT "reviewableId"
            FROM reviews
            WHERE "userId" = $1::uuid
              AND "reviewableType" = $2
          )
          AND NOT EXISTS (
            SELECT 1 FROM reviews r
            WHERE r."reviewableId" = t.id
              AND r."reviewableType" = $2
              AND r.text <> '[redacted-gdpr]'
          )
          `,
          [userId, type],
        );
      }
    } catch (e: unknown) {
      const code =
        e && typeof e === 'object' && 'code' in e
          ? String((e as { code?: unknown }).code)
          : '';
      if (code === '42P01') {
        this.logger.warn('GDPR reviews scrub skipped (table missing)');
        return;
      }
      this.logger.warn(`GDPR reviews scrub failed for ${userId}: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish reviews scrub. Retry or contact support.',
      );
    }
  }

  private async listPartnerVerificationRowsForEmail(
    priorEmail: string,
  ): Promise<Array<{ id: string; documents: Record<string, unknown> | null }>> {
    const email = (priorEmail ?? '').trim().toLowerCase();
    if (
      !email ||
      email.length < 3 ||
      !email.includes('@') ||
      email.startsWith('deleted+')
    ) {
      return [];
    }
    try {
      return await this.dataSource.query(
        `
        SELECT id, documents
        FROM admin_verification_requests
        WHERE LOWER(COALESCE(documents->>'contactEmail', '')) = $1
          AND (
            documents ? 'proofDocumentUrl'
            OR documents ? 'contactEmail'
            OR documents ? 'contactPhone'
          )
        `,
        [email],
      );
    } catch (e: unknown) {
      const code =
        e && typeof e === 'object' && 'code' in e
          ? String((e as { code?: unknown }).code)
          : '';
      if (code === '42P01') {
        this.logger.warn('GDPR partner-proof query skipped (table missing)');
        return [];
      }
      this.logger.warn(`GDPR partner-proof query failed: ${e}`);
      throw new ServiceUnavailableException(
        'Account deletion could not finish partner-proof scrub. Retry or contact support.',
      );
    }
  }

  /** Collect proof URLs for disk unlink (does not mutate rows). */
  private async collectPartnerProofUrlsForEmail(
    priorEmail: string,
  ): Promise<string[]> {
    const rows = await this.listPartnerVerificationRowsForEmail(priorEmail);
    const proofUrls: string[] = [];
    for (const row of rows) {
      const proof = row.documents?.proofDocumentUrl;
      if (typeof proof === 'string' && proof.trim()) {
        proofUrls.push(proof.trim());
      }
    }
    return proofUrls;
  }

  /** Clear partner ownership proof URLs + contact PII on verification requests. */
  private async scrubPartnerProofDocumentsForEmail(
    priorEmail: string,
  ): Promise<void> {
    const rows = await this.listPartnerVerificationRowsForEmail(priorEmail);
    for (const row of rows) {
      const docs = row.documents ? { ...row.documents } : {};
      delete docs.proofDocumentUrl;
      if (typeof docs.contactEmail === 'string') {
        docs.contactEmail = 'redacted@divehub.local';
      }
      if (typeof docs.contactPhone === 'string') {
        docs.contactPhone = null;
      }
      await this.dataSource.query(
        `
        UPDATE admin_verification_requests
        SET documents = $2::jsonb, "updatedAt" = NOW()
        WHERE id = $1::uuid
        `,
        [row.id, JSON.stringify(docs)],
      );
    }
  }

  /** Run one GDPR participant scrub; 42P01 (undefined_table) only is ignored. */
  private async runGdprParticipantScrub(
    label: string,
    sql: string,
    params: string[],
  ): Promise<void> {
    try {
      await this.dataSource.query(sql, params);
    } catch (e: unknown) {
      const code =
        e &&
        typeof e === 'object' &&
        'code' in e &&
        typeof (e as { code?: unknown }).code === 'string'
          ? (e as { code: string }).code
          : e &&
              typeof e === 'object' &&
              'driverError' in e &&
              (e as { driverError?: { code?: string } }).driverError?.code
            ? String(
                (e as { driverError?: { code?: string } }).driverError?.code,
              )
            : '';
      if (code === '42P01') {
        this.logger.warn(
          `GDPR ${label} participant scrub skipped (table missing)`,
        );
        return;
      }
      this.logger.error(
        `GDPR ${label} participant scrub failed for ${params[0]}: ${e}`,
      );
      throw new ServiceUnavailableException(
        'Account deletion could not finish contact scrub. Retry or contact support.',
      );
    }
  }
}
