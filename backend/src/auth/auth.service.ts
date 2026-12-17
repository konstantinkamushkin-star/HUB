import {
  Injectable,
  UnauthorizedException,
  BadRequestException,
  NotFoundException,
  ConflictException,
  ServiceUnavailableException,
  Logger,
  Inject,
  forwardRef,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { EventEmitter2 } from '@nestjs/event-emitter';
import { JwtService } from '@nestjs/jwt';
import { InjectRepository } from '@nestjs/typeorm';
import { EntityManager, IsNull, Repository } from 'typeorm';
import * as bcrypt from 'bcryptjs';
import { createHash, randomBytes, randomUUID } from 'crypto';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { RefreshTokenEntity } from './entities/refresh-token.entity';
import { RegisterDto } from './dto/register.dto';
import { LoginDto } from './dto/login.dto';
import { ForgotPasswordDto } from './dto/forgot-password.dto';
import { VerifyResetCodeDto } from './dto/verify-reset-code.dto';
import { ResetPasswordDto } from './dto/reset-password.dto';
import { MailService } from '../mail/mail.service';
import { AppleAuthDto } from './dto/apple-auth.dto';
import { GoogleAuthDto } from './dto/google-auth.dto';
import { OAuthCompleteSignupDto } from './dto/oauth-complete-signup.dto';
import { applyEmergencyConcurrency } from './emergency-concurrency';
import { applyAdminDashboardLayoutConcurrency } from './admin-dashboard-layout-concurrency';
import { applySavedGearProfilesConcurrency } from './saved-gear-profiles-concurrency';
import {
  verifyAppleIdentityToken,
  verifyGoogleIdentityToken,
} from './oauth-id-token.util';
import { UserAccountStatus } from '../common/statuses';
import { privacyAllows } from '../common/diver-profile.util';
import {
  generatePasswordResetCode,
  hashPasswordResetCode,
  normalizePasswordResetCode,
  normalizePasswordResetEmail,
  passwordMeetsPolicy,
  passwordResetCodeMatches,
} from './auth-password.util';
import { withAuthFailureReason } from './auth-failure';
import { isAdminRole } from './rbac/admin-roles';
import {
  ACCESS_TOKEN_TTL,
  ACCESS_TOKEN_TTL_MS,
  AccessTokenRevokeService,
} from './access-token-revoke.service';
import { isAccessJwtPayload } from './access-jwt-payload.util';
import { resolveJwtSecret } from './jwt-secret.util';
import { PushService } from '../push/push.service';
import { normalizeStoredMediaUrl } from '../common/media-url.util';
import { withSignedAvatar } from '../media/sign-avatar-url';
import { MediaService } from '../media/media.service';
import { RuAccountService } from '../ru-accounts/ru-account.service';

/** JWT purpose for admin TOTP step-up (password + OAuth). */
export const ADMIN_PRE_2FA_PURPOSE = 'admin_pre_2fa';

/** Signup JWT for deferred Apple/Google account creation. Not accepted by JwtStrategy (no typ:access). */
export const OAUTH_SIGNUP_PURPOSE = 'oauth_signup';

type OAuthSignupClaims = {
  provider: 'apple' | 'google';
  oauthSub: string;
  email: string | null;
  fn: string | null;
  ln: string | null;
};

type OAuthSignupProfile = {
  username: string;
  firstName: string | null;
  lastName: string | null;
  avatarUrl: string | null;
  countryCode: string;
};

/**
 * Short-lived JWT so an unenrolled admin can call totp enroll endpoints after
 * bootstrap (see AdminPortalAuthService). Not accepted by JwtStrategy.
 */
export const ADMIN_TOTP_ENROLL_PURPOSE = 'admin_totp_enroll';

/** Новые дайверы: PRO на 4 месяца (роль + активная подписка с датой окончания). */
const NEW_DIVER_PRO_TRIAL_MONTHS = 4;

function newDiverProTrialFields(): Pick<
  User,
  'role' | 'subscriptionTier' | 'subscriptionExpiresAt'
> {
  const subscriptionExpiresAt = new Date();
  subscriptionExpiresAt.setMonth(
    subscriptionExpiresAt.getMonth() + NEW_DIVER_PRO_TRIAL_MONTHS,
  );
  return {
    role: 'DIVER_PRO',
    subscriptionTier: 'active',
    subscriptionExpiresAt,
  };
}

/** Fields that must never appear in client-facing user JSON. */
export type UserSecretFields =
  | 'password'
  | 'adminTotpSecret'
  | 'passwordResetCode'
  | 'passwordResetExpires'
  | 'emailChangeCode'
  | 'emailChangeExpires'
  | 'oauthLinkCode'
  | 'oauthLinkExpires'
  | 'oauthLinkProvider'
  | 'oauthLinkSub'
  | 'accountDeleteCode'
  | 'accountDeleteExpires';

/** PII / private profile fields — not for feed, friends, buddy-search, etc. */
export type UserSocialPrivateFields =
  | UserSecretFields
  | 'email'
  | 'phone'
  | 'dateOfBirth'
  | 'diverProfile'
  | 'appleSub'
  | 'googleSub'
  | 'emailVerified'
  | 'phoneVerified'
  | 'mustChangePassword'
  | 'lastLogin'
  | 'adminTotpEnabled'
  | 'mergedIntoUserId'
  | 'deletedAt'
  | 'riskLevel'
  | 'pendingEmail';

/** Убирает секретные поля перед отдачей в JSON (self /admin — may include email). */
export function serializePublicUser(
  user: User,
): Omit<User, UserSecretFields> & {
  appleLinked: boolean;
  googleLinked: boolean;
  hasPassword: boolean;
} {
  const {
    password: _p,
    adminTotpSecret: _t,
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
  return {
    ...rest,
    // Booleans for client unlink UI — raw subs remain for self but apps should prefer these.
    appleLinked: Boolean(user.appleSub?.trim()),
    googleLinked: Boolean(user.googleSub?.trim()),
    hasPassword: Boolean(user.password?.trim()),
  };
}

/**
 * Safe card for other users (feed / friends / buddy search).
 * No email, phone, DOB, diverProfile (medical/privacy JSON), or OAuth subs.
 * Honors showProfilePhoto / showNumberOfDives / showLocation (parity with GET /users/:id).
 * Pass `mediaSigningSecret` (JWT_SECRET) so private avatar URLs get a fresh sig.
 */
export function serializeSocialUser(
  user: User,
  mediaSigningSecret?: string,
): Omit<User, UserSocialPrivateFields> {
  const base = serializePublicUser(user);
  const {
    email: _e,
    phone: _ph,
    dateOfBirth: _dob,
    diverProfile: _dp,
    appleSub: _as,
    googleSub: _gs,
    appleLinked: _al,
    googleLinked: _gl,
    hasPassword: _hp,
    emailVerified: _ev,
    phoneVerified: _pv,
    mustChangePassword: _mcp,
    lastLogin: _ll,
    adminTotpEnabled: _ate,
    mergedIntoUserId: _mu,
    deletedAt: _da,
    riskLevel: _rl,
    ...safe
  } = base;
  const showPhoto = privacyAllows(user, 'showProfilePhoto', true);
  const showDives = privacyAllows(user, 'showNumberOfDives', true);
  const showLocation = privacyAllows(user, 'showLocation', true);
  const gated: Omit<User, UserSocialPrivateFields> = {
    ...safe,
    avatarUrl: showPhoto ? safe.avatarUrl ?? null : null,
    countryCode: showLocation ? safe.countryCode ?? null : null,
    totalDives: showDives ? safe.totalDives ?? 0 : 0,
    totalDiveTime: showDives ? safe.totalDiveTime ?? 0 : 0,
    maxDepth: showDives ? safe.maxDepth : null,
  };
  return mediaSigningSecret
    ? withSignedAvatar(gated, mediaSigningSecret)
    : gated;
}

/** Профиль для клиента: id дайв-центра / магазина (в таблице users этих полей нет). */
export type PublicUserWithPartners = Omit<User, UserSecretFields> & {
  diveCenterId: string | null;
  shopId: string | null;
  appleLinked: boolean;
  googleLinked: boolean;
  hasPassword: boolean;
};

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return v !== null && typeof v === 'object' && !Array.isArray(v);
}

/** Privileged / identity keys clients must not plant inside diverProfile JSON. */
const DIVER_PROFILE_FORBIDDEN_KEYS = new Set([
  'role',
  'isAdmin',
  'is_admin',
  'admin',
  'permissions',
  'subscriptionTier',
  'subscriptionExpiresAt',
  'accountStatus',
  'mustChangePassword',
  'emailVerified',
  'phoneVerified',
  'password',
  'adminTotpSecret',
  'adminTotpEnabled',
  // Gear-kit concurrency: server-owned / check-only (never client-authored).
  'savedGearProfilesRev',
  'savedGearProfilesUpdatedAt',
  'expectedSavedGearProfilesRev',
  // Emergency / medical blob concurrency: server-owned / check-only.
  'emergencyRev',
  'emergencyUpdatedAt',
  'expectedEmergencyRev',
  // Partner admin home layout concurrency: server-owned / check-only.
  'adminDashboardLayoutRev',
  'adminDashboardLayoutUpdatedAt',
  'expectedAdminDashboardLayoutRev',
  // Notification prefs: owned by PATCH .../settings/notifications only.
  'notificationSettings',
  'notificationSettingsRev',
  'notificationSettingsUpdatedAt',
  'expectedNotificationSettingsRev',
  // Field-visibility + column privacy flags: owned by PATCH .../settings/privacy only.
  // Never LWW-merge nested `privacy` via PATCH /auth/me (would race privacySettingsRev columns).
  'privacy',
]);

/** Deep-merge nested plain objects; overwrites arrays and scalars. */
function mergeDiverProfile(
  current: Record<string, unknown> | null | undefined,
  patch: Record<string, unknown>,
): Record<string, unknown> {
  const base: Record<string, unknown> =
    current && isPlainObject(current) ? { ...current } : {};
  for (const key of Object.keys(patch)) {
    if (DIVER_PROFILE_FORBIDDEN_KEYS.has(key)) {
      continue;
    }
    const pv = patch[key];
    const bv = base[key];
    if (isPlainObject(pv) && isPlainObject(bv)) {
      base[key] = mergeDiverProfile(bv, pv);
    } else {
      base[key] = pv;
    }
  }
  return base;
}

/** Normalized unique handle: lowercase, no @, 3–30 chars [a-z0-9_]. */
export function normalizeUsernameHandle(raw: unknown): string | null {
  if (raw === null || raw === undefined) {
    return null;
  }
  if (typeof raw !== 'string') {
    return null;
  }
  const s = raw.trim().replace(/^@+/g, '').toLowerCase();
  if (!s) {
    return null;
  }
  if (!/^[a-z0-9_]{3,30}$/.test(s)) {
    return null;
  }
  return s;
}

@Injectable()
export class AuthService {
  private readonly logger = new Logger(AuthService.name);
  /**
   * After a refresh rotates jti A→B, a second in-flight request still presenting A
   * must not wipe the session (multi-device / overlapping 401 refresh race).
   */
  private static readonly REFRESH_REUSE_GRACE_MS = 60_000;

  /** In-process single-flight for the same refresh jti (same Node instance). */
  private readonly refreshInFlight = new Map<
    string,
    Promise<{
      accessToken: string;
      refreshToken: string;
      user: unknown;
      mustChangePassword: boolean;
    }>
  >();

  constructor(
    @InjectRepository(User)
    private userRepository: Repository<User>,
    @InjectRepository(DiveCenterEntity)
    private diveCentersRepo: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private shopsRepo: Repository<ShopEntity>,
    @InjectRepository(RefreshTokenEntity)
    private refreshTokenRepo: Repository<RefreshTokenEntity>,
    private jwtService: JwtService,
    private readonly mailService: MailService,
    private readonly configService: ConfigService,
    private readonly eventEmitter: EventEmitter2,
    private readonly accessRevoke: AccessTokenRevokeService,
    private readonly pushService: PushService,
    @Inject(forwardRef(() => MediaService))
    private readonly mediaService: MediaService,
    private readonly ruAccounts: RuAccountService,
  ) {}

  /**
   * Resolves which dive center a user is associated with (UI / read context).
   * Order: `owner_id`, then roster `instructor_ids`.
   *
   * IMPORTANT: Do **not** use this alone to authorize priced catalog writes
   * (center services / courses create-update-delete). Those paths must require
   * `owner_id` (or staff `MANAGE_BILLING`) — roster instructors must not mutate
   * priced catalog. See `CenterServicesService.assertCanManageCenter` and
   * `CoursesService.assertActorCanManageCenter`.
   */
  /** Для привязки центра в UI / read-путях (в `users` поля dive_center_id нет). */
  async getDiveCenterIdForUser(userId: string): Promise<string | null> {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      return null;
    }
    return this.resolveDiveCenterIdForUser(user);
  }

  /** Уникальный @handle для OAuth и завершения онбординга без ручного ввода. */
  private async assignUsernameIfMissing(user: User): Promise<void> {
    if (user.username?.trim()) {
      return;
    }
    const emailLocal = (user.email ?? '').split('@')[0] ?? '';
    let base =
      normalizeUsernameHandle(emailLocal) ??
      normalizeUsernameHandle(`diver_${user.id.replace(/-/g, '').slice(0, 12)}`);
    if (!base) {
      base = 'diver_user';
    }
    const candidate = await this.findFreeUsername(base, user.id);
    if (!candidate) {
      return;
    }
    user.username = candidate;
    const merged: Record<string, unknown> =
      user.diverProfile && typeof user.diverProfile === 'object'
        ? { ...user.diverProfile }
        : {};
    merged['username'] = candidate;
    const displayRaw = `${user.firstName ?? ''} ${user.lastName ?? ''}`.trim();
    if (
      displayRaw.length >= 2 &&
      (merged['displayName'] == null ||
        String(merged['displayName']).trim().length < 2)
    ) {
      merged['displayName'] = displayRaw;
    }
    user.diverProfile = merged;
    await this.userRepository.save(user);
  }

  /** First free `<base>`, `<base>_1`, … across local + RU stores. */
  private async findFreeUsername(base: string, ownerId?: string): Promise<string | null> {
    for (let i = 0; i < 32; i++) {
      const suffix = i === 0 ? '' : `_${i}`;
      const candidate = `${base}${suffix}`.slice(0, 30);
      const taken = await this.userRepository.findOne({
        where: { username: candidate },
      });
      const takenInRu = await this.ruAccounts.isUsernameTaken(candidate, ownerId);
      if ((!taken || taken.id === ownerId) && !takenInRu) {
        return candidate;
      }
    }
    return null;
  }

  private async isUsernameTakenAnywhere(username: string): Promise<boolean> {
    const taken = await this.userRepository.findOne({ where: { username } });
    if (taken) {
      return true;
    }
    return this.ruAccounts.isUsernameTaken(username);
  }

  private async resolveDiveCenterIdForUser(user: User): Promise<string | null> {
    const byOwner = await this.diveCentersRepo.findOne({
      where: { owner_id: user.id },
      select: ['id'],
    });
    if (byOwner) {
      return byOwner.id;
    }

    const byInstructorSlot = await this.diveCentersRepo
      .createQueryBuilder('dc')
      .select(['dc.id'])
      .where(':uid = ANY(dc.instructor_ids)', { uid: user.id })
      .getOne();
    if (byInstructorSlot) {
      return byInstructorSlot.id;
    }

    // Catalog email equality is not ownership (profile email is user-controlled).

    return null;
  }

  private async findUserByPasswordResetEmail(raw: string): Promise<User | null> {
    const e = normalizePasswordResetEmail(raw);
    if (!e) {
      return null;
    }
    return this.findUserByEmailAnywhere(e);
  }

  /** Local row, or the Russian vault when the email is not stored on this server. */
  private async findUserByEmailAnywhere(email: string): Promise<User | null> {
    const normalized = email?.trim().toLowerCase();
    if (!normalized) return null;
    const viaVault = await this.ruAccounts.findUserByEmail(normalized);
    if (viaVault) return viaVault;
    return this.userRepository
      .createQueryBuilder('u')
      .where('LOWER(TRIM(u.email)) = :e', { e: normalized })
      .getOne();
  }

  private async findUserByOAuthSub(
    provider: 'apple' | 'google',
    sub: string,
  ): Promise<User | null> {
    const local = await this.userRepository.findOne({
      where: provider === 'apple' ? { appleSub: sub } : { googleSub: sub },
    });
    if (local) return local;
    return this.ruAccounts.findUserByOAuthSub(provider, sub);
  }

  private mediaSigningSecret(): string {
    return resolveJwtSecret(this.configService);
  }

  /** On-read: move legacy public avatar files into private user-media (GET /auth/me). */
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

  private async toPublicUserWithPartners(user: User): Promise<PublicUserWithPartners> {
    const base = withSignedAvatar(
      serializePublicUser(user),
      this.mediaSigningSecret(),
    );
    const [diveCenterId, shop] = await Promise.all([
      this.resolveDiveCenterIdForUser(user),
      this.shopsRepo.findOne({
        where: { owner_id: user.id },
        select: ['id'],
      }),
    ]);
    return {
      ...base,
      diveCenterId,
      shopId: shop?.id ?? null,
    };
  }

  /**
   * В средах с неполными миграциями таблицы/колонки партнёров могут отсутствовать.
   * В таком случае не роняем auth-флоу (register/login/me), а возвращаем базовый профиль.
   */
  private async toPublicUserWithPartnersSafe(user: User): Promise<PublicUserWithPartners> {
    const migrated = await this.migrateAvatarIfNeeded(user);
    try {
      return await this.toPublicUserWithPartners(migrated);
    } catch (error) {
      this.logger.warn(
        `Partner enrichment failed for user ${migrated.id}: ${error instanceof Error ? error.message : String(error)}`,
      );
      return {
        ...withSignedAvatar(
          serializePublicUser(migrated),
          this.mediaSigningSecret(),
        ),
        diveCenterId: null,
        shopId: null,
      };
    }
  }

  async register(registerDto: RegisterDto) {
    const {
      email,
      password,
      username: rawUsername,
      phone,
      countryCode: rawCountry,
      personalDataConsent,
      personalDataConsentText,
    } = registerDto;

    if (!personalDataConsent) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data processing consent is required'),
        'consent_required',
      );
    }

    // Normalize email to lowercase for consistency
    const emailNormalized = email?.toLowerCase().trim();

    // Check if user already exists (case-insensitive)
    const existingUser = await this.findUserByEmailAnywhere(emailNormalized);

    if (existingUser) {
      throw withAuthFailureReason(
        new BadRequestException('User with this email already exists'),
        'email_already_exists',
      );
    }

    const hasUsername =
      typeof rawUsername === 'string' && rawUsername.trim().length > 0;
    const username = hasUsername ? normalizeUsernameHandle(rawUsername) : null;
    if (hasUsername && !username) {
      throw withAuthFailureReason(
        new BadRequestException(
          'Invalid username: use 3-30 lowercase letters, numbers, or underscores',
        ),
        'invalid_username',
      );
    }
    if (username && (await this.isUsernameTakenAnywhere(username))) {
      throw withAuthFailureReason(
        new ConflictException('Username already taken'),
        'username_taken',
      );
    }

    const firstName = registerDto.firstName?.trim() || username || undefined;
    const lastName = registerDto.lastName?.trim() || undefined;

    // Hash password
    const hashedPassword = await bcrypt.hash(password, 10);

    const countryCode = rawCountry.trim().toUpperCase();

    // Email, password, @handle and country are collected at sign-up; the rest of the
    // diver profile is optional and filled in later from the profile screen.
    const diverProfile: Record<string, unknown> = { onboardingCompleted: true };
    if (username) {
      diverProfile['username'] = username;
      diverProfile['displayName'] = username;
    }

    // Create user with normalized email
    const user = this.userRepository.create({
      email: emailNormalized,
      password: hashedPassword,
      firstName,
      lastName,
      phone,
      username,
      countryCode,
      diverProfile,
      ...newDiverProTrialFields(),
    });

    let savedUser: User;
    try {
      savedUser = await this.userRepository.save(user);
    } catch (e) {
      const pg = e as { code?: string; detail?: string };
      if (username && pg?.code === '23505' && String(pg.detail ?? '').includes('username')) {
        throw withAuthFailureReason(
          new ConflictException('Username already taken'),
          'username_taken',
        );
      }
      throw e;
    }
    if (!savedUser.username) {
      await this.assignUsernameIfMissing(savedUser);
    }

    this.logger.log(
      `Personal data consent accepted for ${emailNormalized} at ${new Date().toISOString()}; text length=${personalDataConsentText.trim().length}`,
    );

    const tokens = await this.generateTokens(savedUser.id);

    return {
      ...tokens,
      user: await this.toPublicUserWithPartnersSafe(savedUser),
    };
  }

  /** Проверка email+password; кидает Unauthorized при ошибке. */
  async validateCredentials(email: string, password: string): Promise<User> {
    const emailNormalized = email?.toLowerCase().trim();
    const user = await this.findUserByEmailAnywhere(emailNormalized);
    if (!user) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid email or password'),
        'user_not_found',
      );
    }
    this.assertAccountAllowsSession(user);
    if (!user.password) {
      this.logger.warn(`User ${user.id} has empty password hash`);
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid email or password'),
        'oauth_account_no_password',
      );
    }
    let isPasswordValid = false;
    try {
      isPasswordValid = await bcrypt.compare(password, user.password);
    } catch (e) {
      this.logger.warn(
        `bcrypt.compare failed for user ${user.id}: ${e instanceof Error ? e.message : String(e)}`,
      );
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid email or password'),
        'password_compare_failed',
      );
    }
    if (!isPasswordValid) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid email or password'),
        'invalid_password',
      );
    }
    return user;
  }

  async touchLastLogin(userId: string): Promise<void> {
    try {
      await this.userRepository
        .createQueryBuilder()
        .update(User)
        .set({ lastLogin: new Date() })
        .where('id = :id', { id: userId })
        .execute();
    } catch (error) {
      this.logger.warn('Failed to update lastLogin:', error);
    }
  }

  /**
   * Mint access + refresh. When `revokeExisting` is true (password / admin
   * password-login paths), wipe prior refresh rows first so a stolen refresh
   * cannot outlive a new password sign-in. OAuth multi-device stays concurrent
   * until explicit logout — do not pass revokeExisting there.
   */
  async issueTokenPair(
    userId: string,
    opts?: { revokeExisting?: boolean },
  ) {
    if (opts?.revokeExisting) {
      await this.revokeAllRefreshTokensForUser(userId);
      this.emitSessionInvalidate(userId);
    }
    return this.generateTokens(userId);
  }

  /** Close chat sockets / clients that should drop after session wipe. */
  emitSessionInvalidate(userId: string): void {
    void this.accessRevoke.setUserRevokeEpoch(userId);
    this.eventEmitter.emit('user.session.invalidate', { userId });
  }

  /** Admin roles with TOTP enrolled must complete step-up before session mint. */
  needsAdminTwoFactor(
    user: Pick<User, 'role' | 'adminTotpEnabled' | 'adminTotpSecret'>,
  ): boolean {
    return (
      isAdminRole(user.role) &&
      Boolean(user.adminTotpEnabled && user.adminTotpSecret)
    );
  }

  async issueAdminPre2faChallenge(user: User): Promise<{
    requiresTwoFactor: true;
    preAuthToken: string;
  }> {
    const preAuthToken = await this.jwtService.signAsync(
      { sub: user.id, purpose: ADMIN_PRE_2FA_PURPOSE },
      { expiresIn: '5m' },
    );
    return {
      requiresTwoFactor: true as const,
      preAuthToken,
    };
  }

  private passwordResetPepper(): string {
    return resolveJwtSecret(this.configService);
  }

  /**
   * Blocks deleted / suspended / banned / merged accounts from login, refresh, OAuth.
   */
  assertAccountAllowsSession(
    user: Pick<User, 'accountStatus' | 'deletedAt'>,
  ): void {
    if (user.deletedAt || user.accountStatus === UserAccountStatus.DELETED) {
      throw withAuthFailureReason(
        new UnauthorizedException('Account is deleted'),
        'account_deleted',
      );
    }
    if (
      user.accountStatus === UserAccountStatus.SUSPENDED ||
      user.accountStatus === UserAccountStatus.BANNED ||
      user.accountStatus === UserAccountStatus.MERGED
    ) {
      throw withAuthFailureReason(
        new UnauthorizedException('Account is not allowed to sign in'),
        'account_disabled',
      );
    }
  }

  /**
   * Staff roles must not mint diver-app sessions without TOTP. Enrolled admins
   * get a pre-2FA challenge; unenrolled ones must use the admin portal to enroll.
   * Returns a challenge payload when TOTP is enrolled, otherwise null.
   */
  private async adminDiverAppLoginGate(
    user: User,
    extras?: { isNewUser?: boolean },
  ): Promise<Record<string, unknown> | null> {
    if (!isAdminRole(user.role)) {
      return null;
    }
    if (this.needsAdminTwoFactor(user)) {
      const challenge = await this.issueAdminPre2faChallenge(user);
      return {
        ...challenge,
        user: await this.toPublicUserWithPartnersSafe(user),
        mustChangePassword: user.mustChangePassword === true,
        ...(extras?.isNewUser !== undefined ? { isNewUser: extras.isNewUser } : {}),
      };
    }
    throw withAuthFailureReason(
      new UnauthorizedException(
        'Admin accounts must sign in via the admin portal',
      ),
      'admin_portal_required',
    );
  }

  async login(loginDto: LoginDto) {
    const user = await this.validateCredentials(loginDto.email, loginDto.password);
    await this.expireProTrialIfNeededByUserId(user.id);
    const freshPre = await this.userRepository.findOne({ where: { id: user.id } });
    const uPre = freshPre ?? user;

    const adminGate = await this.adminDiverAppLoginGate(uPre);
    if (adminGate) {
      return adminGate;
    }

    await this.touchLastLogin(user.id);
    let tokens: { accessToken: string; refreshToken: string };
    try {
      // Product choice: password login revokes all prior refresh sessions so a
      // stolen refresh cannot survive "signed in again with password". OAuth
      // multi-device remains concurrent until POST /auth/logout.
      tokens = await this.issueTokenPair(user.id, { revokeExisting: true });
    } catch (e) {
      this.logger.error(
        `JWT sign failed for user ${user.id}: ${e instanceof Error ? e.message : e}`,
        e instanceof Error ? e.stack : undefined,
      );
      throw withAuthFailureReason(
        e instanceof Error ? e : new Error(String(e)),
        'token_issue_failed',
      );
    }
    const fresh = await this.userRepository.findOne({ where: { id: user.id } });
    const u = fresh ?? user;
    return {
      requiresTwoFactor: false as const,
      ...tokens,
      user: await this.toPublicUserWithPartnersSafe(u),
      mustChangePassword: u.mustChangePassword === true,
    };
  }

  async validateUser(userId: string) {
    const user = await this.userRepository.findOne({
      where: { id: userId },
    });

    if (!user) {
      throw new UnauthorizedException('User not found');
    }
    this.assertAccountAllowsSession(user);

    await this.expireProTrialIfNeededByUserId(userId);
    const fresh =
      (await this.userRepository.findOne({ where: { id: userId } })) ?? user;
    return this.toPublicUserWithPartnersSafe(fresh);
  }

  /**
   * По истечении subscriptionExpiresAt снимаем DIVER_PRO → DIVER_BASIC,
   * чтобы клиент и API снова считали пользователя без активного PRO.
   */
  private async expireProTrialIfNeededByUserId(userId: string): Promise<void> {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      return;
    }
    if (
      user.role === 'DIVER_PRO' &&
      user.subscriptionTier === 'active' &&
      user.subscriptionExpiresAt &&
      user.subscriptionExpiresAt < new Date()
    ) {
      user.role = 'DIVER_BASIC';
      user.subscriptionTier = 'expired';
      await this.userRepository.save(user);
      this.logger.log(
        `PRO period ended for user ${userId}; role set to DIVER_BASIC, subscriptionTier=expired`,
      );
    }
  }

  async updateProfile(
    userId: string,
    dto: {
      email?: string;
      firstName?: string;
      lastName?: string;
      phone?: string;
      bio?: string;
      language?: string;
      avatarUrl?: string;
      countryCode?: string;
      diverProfile?: Record<string, unknown>;
    },
  ): Promise<PublicUserWithPartners> {
    const touchesGearKits =
      dto.diverProfile !== undefined &&
      isPlainObject(dto.diverProfile) &&
      Object.prototype.hasOwnProperty.call(
        dto.diverProfile,
        'savedGearProfiles',
      );
    const touchesEmergency =
      dto.diverProfile !== undefined &&
      isPlainObject(dto.diverProfile) &&
      Object.prototype.hasOwnProperty.call(dto.diverProfile, 'emergency');
    const touchesAdminDashboardLayout =
      dto.diverProfile !== undefined &&
      isPlainObject(dto.diverProfile) &&
      Object.prototype.hasOwnProperty.call(
        dto.diverProfile,
        'adminDashboardLayout',
      );

    // Serialize gear-kit / emergency / admin-layout writes so two devices cannot
    // both pass the same rev check.
    if (
      touchesGearKits ||
      touchesEmergency ||
      touchesAdminDashboardLayout
    ) {
      return this.userRepository.manager.transaction(async (em) => {
        const user = await em.findOne(User, {
          where: { id: userId },
          lock: { mode: 'pessimistic_write' },
        });
        if (!user) {
          throw new UnauthorizedException('User not found');
        }
        await this.applyProfileDtoToUser(user, dto, em);
        await em.save(user);
        return this.toPublicUserWithPartnersSafe(user);
      });
    }

    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new UnauthorizedException('User not found');
    }
    await this.applyProfileDtoToUser(user, dto, this.userRepository.manager);
    await this.userRepository.save(user);
    return this.toPublicUserWithPartnersSafe(user);
  }

  private async applyProfileDtoToUser(
    user: User,
    dto: {
      email?: string;
      firstName?: string;
      lastName?: string;
      phone?: string;
      bio?: string;
      language?: string;
      avatarUrl?: string;
      countryCode?: string;
      diverProfile?: Record<string, unknown>;
    },
    em: EntityManager,
  ): Promise<void> {
    const userId = user.id;

    if (dto.email !== undefined) {
      await this.beginEmailChangeIfNeeded(user, dto.email, em);
    }

    if (dto.firstName !== undefined) {
      user.firstName = dto.firstName.trim();
    }
    if (dto.lastName !== undefined) {
      user.lastName = dto.lastName.trim() || null;
    }
    if (dto.phone !== undefined) {
      const v = String(dto.phone ?? '').trim();
      user.phone = v.length > 0 ? v : undefined;
    }
    if (dto.bio !== undefined) {
      const v = String(dto.bio ?? '').trim();
      user.bio = v.length > 0 ? v : null;
    }
    if (dto.language !== undefined) {
      const v = dto.language.trim().toLowerCase();
      user.language = v.length > 0 ? v.slice(0, 16) : 'en';
    }
    if (dto.avatarUrl !== undefined) {
      const v = String(dto.avatarUrl ?? '').trim();
      if (!v) {
        user.avatarUrl = undefined;
      } else {
        // Persist canonical path (strip signed-query); allow preset: and media paths.
        const normalized = v.startsWith('preset:')
          ? v.slice(0, 500)
          : normalizeStoredMediaUrl(v).slice(0, 500);
        user.avatarUrl = normalized.length > 0 ? normalized : undefined;
      }
    }
    if (dto.countryCode !== undefined) {
      const v = String(dto.countryCode ?? '').trim().toUpperCase();
      user.countryCode = v.length > 0 ? v.slice(0, 8) : undefined;
    }
    if (dto.diverProfile !== undefined && isPlainObject(dto.diverProfile)) {
      const prev =
        user.diverProfile && isPlainObject(user.diverProfile)
          ? (user.diverProfile as Record<string, unknown>)
          : {};
      let merged = mergeDiverProfile(prev, dto.diverProfile);
      merged = applySavedGearProfilesConcurrency(prev, dto.diverProfile, merged);
      merged = applyEmergencyConcurrency(prev, dto.diverProfile, merged);
      merged = applyAdminDashboardLayoutConcurrency(
        prev,
        dto.diverProfile,
        merged,
      );
      user.diverProfile = merged;
    }

    const merged =
      user.diverProfile && isPlainObject(user.diverProfile)
        ? (user.diverProfile as Record<string, unknown>)
        : {};
    const diverPatch =
      dto.diverProfile !== undefined && isPlainObject(dto.diverProfile)
        ? dto.diverProfile
        : null;
    const patchTouchedUsername = !!(
      diverPatch && Object.prototype.hasOwnProperty.call(diverPatch, 'username')
    );

    const rawUsername = merged['username'];
    if (
      patchTouchedUsername &&
      rawUsername !== null &&
      rawUsername !== undefined &&
      typeof rawUsername !== 'string'
    ) {
      throw new BadRequestException('Invalid username');
    }
    const normalizedFromProfile = normalizeUsernameHandle(rawUsername);

    if (normalizedFromProfile) {
      const taken = await em.findOne(User, {
        where: { username: normalizedFromProfile },
      });
      const takenInRu = await this.ruAccounts.isUsernameTaken(
        normalizedFromProfile,
        userId,
      );
      if ((taken && taken.id !== userId) || takenInRu) {
        throw new ConflictException('Username already taken');
      }
      user.username = normalizedFromProfile;
      merged['username'] = normalizedFromProfile;
      user.diverProfile = merged;
    } else {
      const nonEmptyStringAttempt =
        typeof rawUsername === 'string' && rawUsername.trim().length > 0;
      if (nonEmptyStringAttempt) {
        throw new BadRequestException(
          'Invalid username: use 3-30 lowercase letters, numbers, or underscores',
        );
      }
      if (patchTouchedUsername && user.username) {
        throw new BadRequestException('Username cannot be removed');
      }
      if (user.username && merged['username'] !== user.username) {
        merged['username'] = user.username;
        user.diverProfile = merged;
      }
    }

    if (merged['onboardingCompleted'] === true && !user.username) {
      await this.assignUsernameIfMissing(user);
    }
  }

  async refreshToken(refreshToken: string) {
    try {
      const payload = this.jwtService.verify(refreshToken) as {
        sub?: string;
        jti?: string;
        typ?: string;
        purpose?: string;
      };
      const userId = payload.sub;
      if (!userId) {
        throw new UnauthorizedException('Invalid or expired refresh token');
      }
      // Require typ:refresh + jti. Reject access / pre-2FA / legacy no-jti tokens
      // (legacy free-mint survived revoke-all).
      if (
        payload.purpose != null ||
        payload.typ !== 'refresh' ||
        typeof payload.jti !== 'string' ||
        !payload.jti
      ) {
        throw new UnauthorizedException('Invalid or expired refresh token');
      }

      const jti = payload.jti;
      const flightKey = `jti:${jti}`;
      const inFlight = this.refreshInFlight.get(flightKey);
      if (inFlight) {
        return inFlight;
      }

      const run = this.performRefreshTokenRotation(userId, jti).finally(() => {
        this.refreshInFlight.delete(flightKey);
      });
      this.refreshInFlight.set(flightKey, run);
      return run;
    } catch (error) {
      if (error instanceof UnauthorizedException) {
        throw error;
      }
      throw new UnauthorizedException('Invalid or expired refresh token');
    }
  }

  /**
   * Rotating refresh with grace reuse: jti is required (server-tracked). Concurrent
   * refresh of an already-rotated jti within {@link AuthService.REFRESH_REUSE_GRACE_MS}
   * rejoins the successor tip (same jti, new access) instead of forking a second chain.
   *
   * Process-local {@link refreshInFlight} plus Postgres `pg_advisory_xact_lock`
   * serialize rotation across pods so dual-mint races cannot both observe an
   * active tip.
   */
  private async performRefreshTokenRotation(userId: string, jti: string) {
    return this.refreshTokenRepo.manager.transaction(async (em) => {
      const lockKey = `auth:refresh:jti:${jti}`;
      await em.query('SELECT pg_advisory_xact_lock(hashtext($1))', [lockKey]);

      const rtRepo = em.getRepository(RefreshTokenEntity);
      const userRepo = em.getRepository(User);

      const stored = await rtRepo.findOne({
        where: { jti },
      });
      if (!stored || stored.userId !== userId) {
        throw new UnauthorizedException('Invalid or expired refresh token');
      }
      if (stored.expiresAt.getTime() <= Date.now()) {
        throw new UnauthorizedException('Invalid or expired refresh token');
      }
      if (stored.revokedAt != null) {
        const ageMs = Date.now() - stored.revokedAt.getTime();
        const withinGrace =
          stored.replacedByJti != null &&
          ageMs >= 0 &&
          ageMs <= AuthService.REFRESH_REUSE_GRACE_MS;
        if (!withinGrace) {
          // Theft signal: reuse of an already-rotated refresh outside grace.
          // Wipe the family so a stolen tip cannot keep minting sessions.
          await this.revokeAllRefreshTokensForUser(userId, rtRepo);
          throw new UnauthorizedException('Invalid or expired refresh token');
        }
        // Race loser (same pod or another): rejoin successor tip — do not fork.
        const tip = await rtRepo.findOne({
          where: { jti: stored.replacedByJti! },
        });
        if (
          tip &&
          tip.userId === userId &&
          tip.revokedAt == null &&
          tip.expiresAt.getTime() > Date.now()
        ) {
          return this.issueRefreshedSession(userId, undefined, {
            userRepo,
            rtRepo,
            reuseTip: tip,
          });
        }
        // Tip already moved on — theft / stale parent; wipe family, do not fork.
        await this.revokeAllRefreshTokensForUser(userId, rtRepo);
        throw new UnauthorizedException('Invalid or expired refresh token');
      }

      return this.issueRefreshedSession(userId, jti, { userRepo, rtRepo });
    });
  }

  private async issueRefreshedSession(
    userId: string,
    rotateFromJti?: string,
    repos?: {
      userRepo: Repository<User>;
      rtRepo: Repository<RefreshTokenEntity>;
      reuseTip?: RefreshTokenEntity;
    },
  ) {
    const userRepo = repos?.userRepo ?? this.userRepository;
    const rtRepo = repos?.rtRepo ?? this.refreshTokenRepo;
    const userRow = await userRepo.findOne({
      where: { id: userId },
    });
    if (!userRow) {
      throw new UnauthorizedException('User not found');
    }
    this.assertAccountAllowsSession(userRow);
    const user = await this.toPublicUserWithPartnersSafe(userRow);
    const tokens = repos?.reuseTip
      ? await this.signTokensForExistingRefreshTip(
          userRow.id,
          repos.reuseTip,
          rtRepo,
        )
      : await this.generateTokens(userRow.id, rotateFromJti, rtRepo);

    return {
      ...tokens,
      user,
      mustChangePassword: userRow.mustChangePassword === true,
    };
  }

  /** Re-sign access + refresh for an existing tip jti (grace / cross-pod join). */
  private async signTokensForExistingRefreshTip(
    userId: string,
    tip: RefreshTokenEntity,
    rtRepo: Repository<RefreshTokenEntity> = this.refreshTokenRepo,
  ) {
    const ttlSec = Math.max(
      1,
      Math.floor((tip.expiresAt.getTime() - Date.now()) / 1000),
    );
    const accessJti = randomUUID();
    const [accessToken, refreshToken] = await Promise.all([
      this.jwtService.signAsync(
        { sub: userId, typ: 'access', jti: accessJti },
        { expiresIn: ACCESS_TOKEN_TTL },
      ),
      this.jwtService.signAsync(
        { sub: userId, jti: tip.jti, typ: 'refresh' },
        { expiresIn: ttlSec },
      ),
    ]);
    // Persist so refresh-only logout can denylist this access jti.
    tip.accessJti = accessJti;
    await rtRepo.update({ jti: tip.jti, userId }, { accessJti });
    return { accessToken, refreshToken };
  }

  async changePassword(
    userId: string,
    dto: { currentPassword: string; newPassword: string },
  ) {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user?.password) {
      throw new UnauthorizedException('User not found');
    }
    const ok = await bcrypt.compare(dto.currentPassword, user.password);
    if (!ok) {
      throw new UnauthorizedException('Invalid current password');
    }
    if (!passwordMeetsPolicy(dto.newPassword)) {
      throw new BadRequestException(
        'New password must contain at least one letter and one number',
      );
    }
    user.password = await bcrypt.hash(dto.newPassword, 10);
    user.mustChangePassword = false;
    await this.userRepository.save(user);
    await this.revokeAllRefreshTokensForUser(userId);
    this.emitSessionInvalidate(userId);
    return { ok: true, user: await this.toPublicUserWithPartnersSafe(user) };
  }

  async forgotPassword(forgotPasswordDto: ForgotPasswordDto) {
    const { email } = forgotPasswordDto;

    const user = await this.findUserByPasswordResetEmail(email);
    const smtpConfigured = this.mailService.isSmtpConfigured();
    const nodeEnv = this.configService.get<string>('NODE_ENV') ?? 'undefined';
    this.logger.log(
      `forgotPassword: userFound=${Boolean(
        user,
      )} smtpConfigured=${smtpConfigured} NODE_ENV=${nodeEnv}`,
    );

    // Always return success message to prevent email enumeration
    // But only generate code if user exists
    if (user) {
      // Generate 6-digit verification code; store HMAC only (never plaintext).
      const resetCode = generatePasswordResetCode();
      const expiresAt = new Date();
      expiresAt.setMinutes(expiresAt.getMinutes() + 15); // Code expires in 15 minutes

      user.passwordResetCode = hashPasswordResetCode(
        resetCode,
        this.passwordResetPepper(),
      );
      user.passwordResetExpires = expiresAt;
      await this.userRepository.save(user);

      // Only expose reset codes in explicit local development — never when NODE_ENV is unset/staging.
      const isDevelopment = this.configService.get<string>('NODE_ENV') === 'development';

      if (isDevelopment && !smtpConfigured) {
        return {
          message: 'If an account with that email exists, a password reset code has been sent.',
          resetCode: resetCode,
          note: 'SMTP not configured - code returned for development purposes only',
        };
      }

      if (smtpConfigured) {
        let sent = false;
        try {
          sent = await this.mailService.sendPasswordReset({
            to: user.email,
            code: resetCode,
            validMinutes: 15,
          });
        } catch (err) {
          this.logger.error(
            `sendPasswordReset failed for ${user.email}: ${err instanceof Error ? err.message : err}`,
          );
          sent = false;
        }
        if (!sent) {
          // Do not leave a live reset code when delivery failed (silent "success").
          user.passwordResetCode = null;
          user.passwordResetExpires = null;
          await this.userRepository.save(user);
          throw new ServiceUnavailableException(
            'Unable to send email right now. Try again later.',
          );
        }
      } else {
        // Non-dev without SMTP: clear staged code and fail closed (do not fake success).
        user.passwordResetCode = null;
        user.passwordResetExpires = null;
        await this.userRepository.save(user);
        this.logger.error(
          `Password reset for ${user.email} aborted: SMTP is not configured`,
        );
        throw new ServiceUnavailableException(
          'Unable to send email right now. Try again later.',
        );
      }
    }

    return {
      message: 'If an account with that email exists, a password reset code has been sent.',
    };
  }

  async verifyResetCode(verifyResetCodeDto: VerifyResetCodeDto) {
    const { email, code } = verifyResetCodeDto;

    const user = await this.findUserByPasswordResetEmail(email);
    const codeNorm = normalizePasswordResetCode(code);
    // Same generic errors as reset — do not reveal whether the email exists.
    if (
      !user ||
      !passwordResetCodeMatches(
        codeNorm,
        user.passwordResetCode,
        this.passwordResetPepper(),
      )
    ) {
      throw new BadRequestException('Invalid or expired verification code');
    }

    if (!user.passwordResetExpires || user.passwordResetExpires < new Date()) {
      throw new BadRequestException('Invalid or expired verification code');
    }

    return {
      message: 'Verification code is valid',
      token: 'verified',
    };
  }

  async resetPassword(resetPasswordDto: ResetPasswordDto) {
    const { email, code, newPassword } = resetPasswordDto;
    const codeNorm = normalizePasswordResetCode(code);
    const emailNorm = normalizePasswordResetEmail(email);

    if (!passwordMeetsPolicy(newPassword)) {
      throw new BadRequestException(
        'New password must contain at least one letter and one number',
      );
    }

    // Hash before the lock so we don't hold FOR UPDATE across bcrypt.
    const hashedPassword = await bcrypt.hash(newPassword, 10);

    // Single-use OTP under row lock: concurrent resets with the same code must
    // not both succeed (TOCTOU on passwordResetCode before clear).
    let userId: string | null = null;
    const located = emailNorm
      ? await this.findUserByEmailAnywhere(emailNorm)
      : null;
    await this.userRepository.manager.transaction(async (em) => {
      const user = located
        ? await em.findOne(User, {
            where: { id: located.id },
            lock: { mode: 'pessimistic_write' },
          })
        : null;
      // Same generic errors as verify — do not reveal whether the email exists.
      if (
        !user ||
        !passwordResetCodeMatches(
          codeNorm,
          user.passwordResetCode,
          this.passwordResetPepper(),
        ) ||
        !user.passwordResetExpires ||
        user.passwordResetExpires < new Date()
      ) {
        throw new BadRequestException('Invalid or expired verification code');
      }

      user.password = hashedPassword;
      user.passwordResetCode = null;
      user.passwordResetExpires = null;
      await em.save(user);
      userId = user.id;
    });

    // Theft recovery: invalidate all refresh sessions (mirrors changePassword).
    if (userId) {
      await this.revokeAllRefreshTokensForUser(userId);
      this.emitSessionInvalidate(userId);
    }

    return {
      message: 'Password has been reset successfully',
    };
  }

  private parseOAuthClientIds(
    multiKey: string,
    singleKey: string,
    fallback: string[] = [],
  ): string[] {
    const raw =
      this.configService.get<string>(multiKey)?.trim() ||
      this.configService.get<string>(singleKey)?.trim() ||
      '';
    if (!raw) {
      return fallback;
    }
    const parsed = raw
      .split(',')
      .map((s) => s.trim())
      .filter(Boolean);
    return parsed.length > 0 ? parsed : fallback;
  }

  private syntheticAppleEmail(sub: string): string {
    const slug = Buffer.from(sub, 'utf8')
      .toString('base64url')
      .replace(/=+$/g, '');
    return `apple.oauth.${slug}@dive-hub.ru`;
  }

  private async findOrCreateOAuthUser(params: {
    provider: 'apple' | 'google';
    sub: string;
    emailHint?: string | null;
    firstNameHint?: string | null;
    lastNameHint?: string | null;
    /** Stop before creating a new account (caller returns a signup token). */
    defer?: boolean;
    /** Handle / name / avatar chosen on the pre-signup screen. */
    profile?: OAuthSignupProfile;
  }): Promise<{ user: User | null; isNewUser: boolean }> {
    const { provider, sub } = params;

    let user = await this.findUserByOAuthSub(provider, sub);
    if (user) {
      const fn = params.firstNameHint?.trim();
      const ln = params.lastNameHint?.trim();
      // Backfill only a nameless account; a cleared last name is the user's choice.
      const hasName = Boolean((user.firstName ?? '').trim());
      let dirty = false;
      if (fn && !hasName) {
        user.firstName = fn;
        dirty = true;
      }
      if (ln && !hasName && !(user.lastName ?? '').trim()) {
        user.lastName = ln;
        dirty = true;
      }
      if (dirty) {
        await this.userRepository.save(user);
      }
      await this.assignUsernameIfMissing(user);
      await this.touchLastLogin(user.id);
      return { user, isNewUser: false };
    }

    const emailNorm = params.emailHint?.toLowerCase().trim() || null;

    if (emailNorm) {
      user = await this.findUserByEmailAnywhere(emailNorm);

      if (user) {
        // Never auto-link OAuth to an existing password (or other) account.
        // Attacker with Google/Apple for victim@email would otherwise take over.
        if (provider === 'apple') {
          if (user.appleSub && user.appleSub === sub) {
            await this.touchLastLogin(user.id);
            return { user, isNewUser: false };
          }
          if (user.appleSub && user.appleSub !== sub) {
            throw withAuthFailureReason(
              new ConflictException({
                message:
                  'This email is already linked to another Apple account',
                reason: 'email_linked_to_other_account',
              }),
              'email_linked_to_other_account',
            );
          }
        } else {
          if (user.googleSub && user.googleSub === sub) {
            await this.touchLastLogin(user.id);
            return { user, isNewUser: false };
          }
          if (user.googleSub && user.googleSub !== sub) {
            throw withAuthFailureReason(
              new ConflictException({
                message:
                  'This email is already linked to another Google account',
                reason: 'email_linked_to_other_account',
              }),
              'email_linked_to_other_account',
            );
          }
        }
        throw withAuthFailureReason(
          new ConflictException({
            message:
              'An account with this email already exists. Confirm with your password or an email code to link Google/Apple.',
            reason: 'oauth_link_required',
            provider,
          }),
          'oauth_link_required',
        );
      }
    }

    if (params.defer) {
      return { user: null, isNewUser: true };
    }

    let email = emailNorm ?? this.syntheticAppleEmail(sub);
    if (!emailNorm) {
      for (let i = 0; i < 8; i++) {
        const taken = await this.findUserByEmailAnywhere(email);
        if (!taken) {
          break;
        }
        email = this.syntheticAppleEmail(`${sub}:${i}:${randomBytes(4).toString('hex')}`);
      }
    }

    const profile = params.profile;
    const fn =
      ((profile ? profile.firstName : params.firstNameHint) ?? '').trim() ||
      profile?.username ||
      null;
    const ln = ((profile ? profile.lastName : params.lastNameHint) ?? '').trim() || null;
    const randomPassword = await bcrypt.hash(randomBytes(48).toString('hex'), 10);
    const diverProfile: Record<string, unknown> = { onboardingCompleted: true };
    if (profile) {
      diverProfile['username'] = profile.username;
      diverProfile['displayName'] = `${fn ?? ''} ${ln ?? ''}`.trim() || profile.username;
    }

    const created = this.userRepository.create({
      email,
      password: randomPassword,
      firstName: fn,
      lastName: ln,
      diverProfile,
      ...(profile ? { username: profile.username } : {}),
      ...(profile?.countryCode
        ? { countryCode: profile.countryCode.trim().toUpperCase() }
        : {}),
      ...(profile?.avatarUrl ? { avatarUrl: profile.avatarUrl } : {}),
      ...newDiverProTrialFields(),
      emailVerified: true,
      mustChangePassword: false,
      ...(provider === 'apple' ? { appleSub: sub } : { googleSub: sub }),
    });

    let saved: User;
    try {
      saved = await this.userRepository.save(created);
    } catch (e) {
      const pg = e as { code?: string; detail?: string };
      if (profile && pg?.code === '23505' && String(pg.detail ?? '').includes('username')) {
        throw withAuthFailureReason(
          new ConflictException('Username already taken'),
          'username_taken',
        );
      }
      throw e;
    }
    await this.assignUsernameIfMissing(saved);
    if (!fn && saved.username) {
      // Same as email sign-up: the handle stands in for a name the provider did not share.
      saved.firstName = saved.username;
      saved.diverProfile = {
        ...(saved.diverProfile ?? {}),
        displayName: saved.username,
      };
      await this.userRepository.save(saved);
    }
    await this.touchLastLogin(saved.id);
    return { user: saved, isNewUser: true };
  }

  private async oauthLoginResponse(
    user: User,
    isNewUser: boolean,
    opts?: { revokeExisting?: boolean },
  ) {
    this.assertAccountAllowsSession(user);
    await this.expireProTrialIfNeededByUserId(user.id);
    const fresh = await this.userRepository.findOne({ where: { id: user.id } });
    const u = fresh ?? user;

    const adminGate = await this.adminDiverAppLoginGate(u, { isNewUser });
    if (adminGate) {
      return adminGate;
    }

    const tokens = await this.issueTokenPair(user.id, {
      revokeExisting: opts?.revokeExisting === true,
    });
    return {
      requiresTwoFactor: false as const,
      ...tokens,
      user: await this.toPublicUserWithPartnersSafe(u),
      mustChangePassword: u.mustChangePassword === true,
      isNewUser,
    };
  }

  async signInWithApple(dto: AppleAuthDto) {
    const audiences = this.parseOAuthClientIds(
      'APPLE_CLIENT_IDS',
      'APPLE_CLIENT_ID',
      [],
    );
    if (audiences.length === 0) {
      throw withAuthFailureReason(
        new ServiceUnavailableException(
          'Apple Sign In is not configured (set APPLE_CLIENT_ID or APPLE_CLIENT_IDS)',
        ),
        'oauth_not_configured',
      );
    }

    if (!dto.personalDataConsent) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data processing consent is required'),
        'consent_required',
      );
    }
    const appleConsentText = dto.personalDataConsentText?.trim() ?? '';
    if (appleConsentText.length < 20) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data consent text is required'),
        'consent_text_required',
      );
    }
    this.logger.log(
      `Apple OAuth personal data consent accepted; text length=${appleConsentText.length}`,
    );

    let payload: Awaited<ReturnType<typeof verifyAppleIdentityToken>>;
    try {
      payload = await verifyAppleIdentityToken(dto.idToken, audiences);
    } catch (e) {
      this.logger.warn(
        `Apple id_token verify failed: ${e instanceof Error ? e.message : e}`,
      );
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid Apple identity token'),
        'invalid_token',
      );
    }

    // Only trust email from the verified Apple id_token. Client-supplied
    // dto.email must not drive account linking (account-takeover vector).
    // Mirror Google: never email-link when Apple reports email_verified=false
    // (e.g. Sign in with Apple at Work & School).
    const emailFromToken =
      typeof payload.email === 'string' ? payload.email.trim() : '';
    const emailVerified = AuthService.isOAuthEmailClaimVerified(
      payload.email_verified,
    );
    const emailHint =
      emailFromToken && emailVerified ? emailFromToken.toLowerCase() : null;
    if (emailFromToken && !emailVerified) {
      this.logger.warn(
        `Apple id_token email present but not verified; skipping email link (sub=${payload.sub})`,
      );
    }

    const fn = dto.firstName?.trim() || undefined;
    const ln = dto.lastName?.trim() || undefined;

    const { user, isNewUser } = await this.findOrCreateOAuthUser({
      provider: 'apple',
      sub: payload.sub,
      emailHint,
      firstNameHint: fn ?? null,
      lastNameHint: ln ?? null,
      defer: dto.deferNewAccount === true,
    });
    if (!user) {
      return this.oauthSignupRequiredResponse({
        provider: 'apple',
        oauthSub: payload.sub,
        email: emailHint,
        fn: fn ?? null,
        ln: ln ?? null,
      });
    }

    return this.oauthLoginResponse(user, isNewUser);
  }

  /** IdP email_verified claim (Apple/Google may send bool or string). */
  static isOAuthEmailClaimVerified(ev: unknown): boolean {
    return ev === true || ev === 'true' || ev === '1';
  }

  async signInWithGoogle(dto: GoogleAuthDto) {
    const audiences = this.parseOAuthClientIds(
      'GOOGLE_CLIENT_IDS',
      'GOOGLE_CLIENT_ID',
    );
    if (audiences.length === 0) {
      throw withAuthFailureReason(
        new ServiceUnavailableException(
          'Google Sign In is not configured (set GOOGLE_CLIENT_ID or GOOGLE_CLIENT_IDS)',
        ),
        'oauth_not_configured',
      );
    }

    if (!dto.personalDataConsent) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data processing consent is required'),
        'consent_required',
      );
    }
    const googleConsentText = dto.personalDataConsentText?.trim() ?? '';
    if (googleConsentText.length < 20) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data consent text is required'),
        'consent_text_required',
      );
    }
    this.logger.log(
      `Google OAuth personal data consent accepted; text length=${googleConsentText.length}`,
    );

    let payload: Awaited<ReturnType<typeof verifyGoogleIdentityToken>>;
    try {
      payload = await verifyGoogleIdentityToken(dto.idToken, audiences);
    } catch (e) {
      this.logger.warn(
        `Google id_token verify failed: ${e instanceof Error ? e.message : e}`,
      );
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid Google ID token'),
        'invalid_token',
      );
    }

    const emailFromToken =
      typeof payload.email === 'string' ? payload.email.trim() : '';
    if (
      !AuthService.isOAuthEmailClaimVerified(payload.email_verified) ||
      !emailFromToken
    ) {
      throw withAuthFailureReason(
        new UnauthorizedException(
          'Google account email is missing or not verified',
        ),
        'google_email_unverified',
      );
    }

    const emailHint = emailFromToken.toLowerCase();

    const fn =
      dto.firstName?.trim() ||
      payload.given_name?.trim() ||
      undefined;
    const ln =
      dto.lastName?.trim() ||
      payload.family_name?.trim() ||
      undefined;

    const { user, isNewUser } = await this.findOrCreateOAuthUser({
      provider: 'google',
      sub: payload.sub,
      emailHint,
      firstNameHint: fn ?? null,
      lastNameHint: ln ?? null,
      defer: dto.deferNewAccount === true,
    });
    if (!user) {
      return this.oauthSignupRequiredResponse({
        provider: 'google',
        oauthSub: payload.sub,
        email: emailHint,
        fn: fn ?? null,
        ln: ln ?? null,
      });
    }

    return this.oauthLoginResponse(user, isNewUser);
  }

  /** Nothing is stored yet: the client shows handle/name/avatar and may cancel freely. */
  private async oauthSignupRequiredResponse(claims: OAuthSignupClaims) {
    const signupToken = await this.jwtService.signAsync(
      { purpose: OAUTH_SIGNUP_PURPOSE, ...claims },
      { expiresIn: '30m' },
    );
    const seed = createHash('sha256')
      .update(`${claims.provider}:${claims.oauthSub}`)
      .digest('hex')
      .slice(0, 12);
    const base =
      normalizeUsernameHandle((claims.email ?? '').split('@')[0] ?? '') ??
      normalizeUsernameHandle(`diver_${seed}`) ??
      'diver_user';
    return {
      requiresSignupCompletion: true as const,
      signupToken,
      provider: claims.provider,
      email: claims.email,
      suggestedUsername: await this.findFreeUsername(base),
      firstName: claims.fn,
      lastName: claims.ln,
    };
  }

  async completeOAuthSignup(dto: OAuthCompleteSignupDto) {
    let claims: OAuthSignupClaims & { purpose?: string };
    try {
      claims = await this.jwtService.verifyAsync(dto.signupToken);
    } catch {
      throw withAuthFailureReason(
        new UnauthorizedException('Signup session expired, sign in again'),
        'invalid_token',
      );
    }
    if (
      claims?.purpose !== OAUTH_SIGNUP_PURPOSE ||
      (claims.provider !== 'apple' && claims.provider !== 'google') ||
      !claims.oauthSub
    ) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid signup token'),
        'invalid_token',
      );
    }

    const username = normalizeUsernameHandle(dto.username);
    if (!username) {
      throw withAuthFailureReason(
        new BadRequestException(
          'Invalid username: use 3-30 lowercase letters, numbers, or underscores',
        ),
        'invalid_username',
      );
    }

    // A double tap (or a second device) may have finished signup already: just sign in.
    const existing = await this.findUserByOAuthSub(claims.provider, claims.oauthSub);
    if (!existing && (await this.isUsernameTakenAnywhere(username))) {
      throw withAuthFailureReason(
        new ConflictException('Username already taken'),
        'username_taken',
      );
    }

    const { user, isNewUser } = await this.findOrCreateOAuthUser({
      provider: claims.provider,
      sub: claims.oauthSub,
      emailHint: claims.email,
      firstNameHint: claims.fn,
      lastNameHint: claims.ln,
      profile: {
        username,
        firstName: dto.firstName?.trim() || null,
        lastName: dto.lastName?.trim() || null,
        avatarUrl: dto.avatarUrl?.trim() || null,
        countryCode: dto.countryCode.trim().toUpperCase(),
      },
    });
    return this.oauthLoginResponse(user, isNewUser);
  }

  /**
   * Stage email change: keep current login email until OTP to the *new* address succeeds.
   */
  private async beginEmailChangeIfNeeded(
    user: User,
    rawEmail: string,
    em: EntityManager,
  ): Promise<void> {
    const next = String(rawEmail ?? '').trim().toLowerCase();
    if (!next) {
      throw new BadRequestException('email cannot be empty');
    }
    if (next === (user.email || '').toLowerCase()) {
      user.pendingEmail = null;
      user.emailChangeCode = null;
      user.emailChangeExpires = null;
      return;
    }
    if (user.pendingEmail && user.pendingEmail.toLowerCase() === next) {
      // Same pending target — re-send OTP below.
    } else {
      const taken = await this.findUserByEmailAnywhere(next);
      if (taken && taken.id !== user.id) {
        throw new ConflictException('Email already registered');
      }
      const pendingTaken = await em
        .createQueryBuilder(User, 'u')
        .where('LOWER(TRIM(u.pendingEmail)) = :e', { e: next })
        .andWhere('u.id != :id', { id: user.id })
        .getOne();
      if (pendingTaken) {
        throw new ConflictException('Email already registered');
      }
    }

    const code = generatePasswordResetCode();
    const expiresAt = new Date();
    expiresAt.setMinutes(expiresAt.getMinutes() + 15);

    const smtpConfigured = this.mailService.isSmtpConfigured();
    const isDevelopment =
      this.configService.get<string>('NODE_ENV') === 'development';

    // Fail closed: never stage pendingEmail if the OTP could not be delivered
    // (except explicit local/dev without SMTP, where the code is logged).
    if (!smtpConfigured && !isDevelopment) {
      throw new ServiceUnavailableException(
        'Unable to send email right now. Try again later.',
      );
    }

    let sent = false;
    if (smtpConfigured) {
      try {
        sent = await this.mailService.sendSecurityCode({
          to: next,
          code,
          purpose: 'email_change',
          validMinutes: 15,
        });
      } catch (err) {
        this.logger.error(
          `email change OTP send failed for ${next}: ${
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
    } else {
      this.logger.warn(
        `email change OTP (dev, no SMTP) user=${user.id} pending=${next} code=${code}`,
      );
    }

    user.pendingEmail = next;
    user.emailChangeCode = hashPasswordResetCode(
      code,
      this.passwordResetPepper(),
    );
    user.emailChangeExpires = expiresAt;
  }

  /**
   * Confirm pending email; also mints a fresh session (email change invalidates refresh).
   */
  async confirmEmailChange(userId: string, codeRaw: string) {
    const codeNorm = normalizePasswordResetCode(codeRaw);

    // Single-use OTP under row lock — concurrent confirms must not both apply
    // the pending email / both mint sessions from the same code.
    const user = await this.userRepository.manager.transaction(async (em) => {
      const locked = await em.findOne(User, {
        where: { id: userId },
        lock: { mode: 'pessimistic_write' },
      });
      if (!locked) {
        throw new UnauthorizedException('User not found');
      }
      this.assertAccountAllowsSession(locked);
      const pending = (locked.pendingEmail ?? '').trim().toLowerCase();
      if (!pending) {
        throw new BadRequestException('No pending email change');
      }
      if (
        !passwordResetCodeMatches(
          codeNorm,
          locked.emailChangeCode,
          this.passwordResetPepper(),
        ) ||
        !locked.emailChangeExpires ||
        locked.emailChangeExpires < new Date()
      ) {
        throw new BadRequestException('Invalid or expired verification code');
      }

      // Read-only occupancy check (no lock on the other user — avoids deadlock
      // if two accounts race email swaps). Unique constraint + catch below.
      const taken = await this.findUserByEmailAnywhere(pending);
      if (taken && taken.id !== locked.id) {
        locked.pendingEmail = null;
        locked.emailChangeCode = null;
        locked.emailChangeExpires = null;
        await em.save(locked);
        throw new ConflictException('Email already registered');
      }

      locked.email = pending;
      locked.emailVerified = true;
      locked.pendingEmail = null;
      locked.emailChangeCode = null;
      locked.emailChangeExpires = null;
      try {
        await em.save(locked);
      } catch (err: unknown) {
        // Unique email race if another txn committed between the taken check and save.
        const msg = err instanceof Error ? err.message : String(err);
        if (/unique|duplicate/i.test(msg)) {
          throw new ConflictException('Email already registered');
        }
        throw err;
      }
      return locked;
    });

    await this.revokeAllRefreshTokensForUser(userId);
    this.emitSessionInvalidate(userId);
    const tokens = await this.issueTokenPair(userId);
    return {
      ...tokens,
      user: await this.toPublicUserWithPartnersSafe(user),
    };
  }

  private async verifyOAuthTokenForLink(params: {
    provider: 'apple' | 'google';
    idToken: string;
  }): Promise<{ sub: string; email: string }> {
    if (params.provider === 'apple') {
      const audiences = this.parseOAuthClientIds(
        'APPLE_CLIENT_IDS',
        'APPLE_CLIENT_ID',
        [],
      );
      if (audiences.length === 0) {
        throw withAuthFailureReason(
          new ServiceUnavailableException(
            'Apple Sign In is not configured (set APPLE_CLIENT_ID or APPLE_CLIENT_IDS)',
          ),
          'oauth_not_configured',
        );
      }
      let payload: Awaited<ReturnType<typeof verifyAppleIdentityToken>>;
      try {
        payload = await verifyAppleIdentityToken(params.idToken, audiences);
      } catch {
        throw withAuthFailureReason(
          new UnauthorizedException('Invalid Apple identity token'),
          'invalid_token',
        );
      }
      const email =
        typeof payload.email === 'string'
          ? payload.email.trim().toLowerCase()
          : '';
      if (!email) {
        throw withAuthFailureReason(
          new BadRequestException(
            'Apple token has no email; cannot link to an existing account',
          ),
          'oauth_email_missing',
        );
      }
      if (!AuthService.isOAuthEmailClaimVerified(payload.email_verified)) {
        throw withAuthFailureReason(
          new UnauthorizedException(
            'Apple account email is not verified; cannot link to an existing account',
          ),
          'apple_email_unverified',
        );
      }
      return { sub: payload.sub, email };
    }

    const audiences = this.parseOAuthClientIds(
      'GOOGLE_CLIENT_IDS',
      'GOOGLE_CLIENT_ID',
    );
    if (audiences.length === 0) {
      throw withAuthFailureReason(
        new ServiceUnavailableException(
          'Google Sign In is not configured (set GOOGLE_CLIENT_ID or GOOGLE_CLIENT_IDS)',
        ),
        'oauth_not_configured',
      );
    }
    let payload: Awaited<ReturnType<typeof verifyGoogleIdentityToken>>;
    try {
      payload = await verifyGoogleIdentityToken(params.idToken, audiences);
    } catch {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid Google ID token'),
        'invalid_token',
      );
    }
    const email =
      typeof payload.email === 'string'
        ? payload.email.trim().toLowerCase()
        : '';
    if (
      !AuthService.isOAuthEmailClaimVerified(payload.email_verified) ||
      !email
    ) {
      throw withAuthFailureReason(
        new UnauthorizedException(
          'Google account email is missing or not verified',
        ),
        'google_email_unverified',
      );
    }
    return { sub: payload.sub, email };
  }

  async sendOAuthLinkCode(dto: {
    provider: 'apple' | 'google';
    idToken: string;
    personalDataConsent: boolean;
    personalDataConsentText: string;
  }) {
    if (!dto.personalDataConsent) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data processing consent is required'),
        'consent_required',
      );
    }
    const consentText = dto.personalDataConsentText?.trim() ?? '';
    if (consentText.length < 20) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data consent text is required'),
        'consent_text_required',
      );
    }

    const { sub, email } = await this.verifyOAuthTokenForLink({
      provider: dto.provider,
      idToken: dto.idToken,
    });

    const existingBySub = await this.findUserByOAuthSub(dto.provider, sub);
    if (existingBySub) {
      return {
        message: 'OAuth identity already linked',
        alreadyLinked: true as const,
      };
    }

    const user = await this.findUserByEmailAnywhere(email);
    if (!user) {
      // Same generic response — do not help email enumeration beyond OAuth email.
      return {
        message:
          'If an account with that email exists, a link confirmation code has been sent.',
      };
    }
    this.assertAccountAllowsSession(user);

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
          to: user.email,
          code,
          purpose: 'oauth_link',
          validMinutes: 15,
        });
      } catch (err) {
        this.logger.error(
          `oauth link OTP send failed for ${user.email}: ${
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

    user.oauthLinkCode = hashPasswordResetCode(
      code,
      this.passwordResetPepper(),
    );
    user.oauthLinkExpires = expiresAt;
    user.oauthLinkProvider = dto.provider;
    user.oauthLinkSub = sub;
    await this.userRepository.save(user);

    if (isDevelopment && !smtpConfigured) {
      return {
        message:
          'If an account with that email exists, a link confirmation code has been sent.',
        emailCode: code,
        note: 'SMTP not configured - code returned for development purposes only',
      };
    }

    return {
      message:
        'If an account with that email exists, a link confirmation code has been sent.',
    };
  }

  async confirmOAuthLink(dto: {
    provider: 'apple' | 'google';
    idToken: string;
    password?: string;
    emailCode?: string;
    personalDataConsent: boolean;
    personalDataConsentText: string;
  }) {
    if (!dto.personalDataConsent) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data processing consent is required'),
        'consent_required',
      );
    }
    const consentText = dto.personalDataConsentText?.trim() ?? '';
    if (consentText.length < 20) {
      throw withAuthFailureReason(
        new BadRequestException('Personal data consent text is required'),
        'consent_text_required',
      );
    }

    const password = dto.password?.trim() ?? '';
    const emailCode = dto.emailCode?.trim() ?? '';
    if (!password && !emailCode) {
      throw withAuthFailureReason(
        new BadRequestException(
          'Provide password or emailCode to confirm OAuth link',
        ),
        'oauth_link_step_up_required',
      );
    }

    const { sub, email } = await this.verifyOAuthTokenForLink({
      provider: dto.provider,
      idToken: dto.idToken,
    });

    const already = await this.findUserByOAuthSub(dto.provider, sub);
    if (already) {
      // Step-up completed — wipe prior sessions (same bar as password sign-in).
      return this.oauthLoginResponse(already, false, { revokeExisting: true });
    }

    const user = await this.findUserByEmailAnywhere(email);
    if (!user) {
      throw withAuthFailureReason(
        new NotFoundException('No account found for this OAuth email'),
        'oauth_link_account_not_found',
      );
    }
    this.assertAccountAllowsSession(user);

    if (dto.provider === 'apple' && user.appleSub && user.appleSub !== sub) {
      throw withAuthFailureReason(
        new ConflictException({
          message: 'This email is already linked to another Apple account',
          reason: 'email_linked_to_other_account',
        }),
        'email_linked_to_other_account',
      );
    }
    if (dto.provider === 'google' && user.googleSub && user.googleSub !== sub) {
      throw withAuthFailureReason(
        new ConflictException({
          message: 'This email is already linked to another Google account',
          reason: 'email_linked_to_other_account',
        }),
        'email_linked_to_other_account',
      );
    }

    let stepUpOk = false;
    if (password) {
      try {
        stepUpOk = await bcrypt.compare(password, user.password);
      } catch {
        stepUpOk = false;
      }
    }
    if (!stepUpOk && emailCode) {
      const codeNorm = normalizePasswordResetCode(emailCode);
      stepUpOk =
        user.oauthLinkProvider === dto.provider &&
        user.oauthLinkSub === sub &&
        passwordResetCodeMatches(
          codeNorm,
          user.oauthLinkCode,
          this.passwordResetPepper(),
        ) &&
        !!user.oauthLinkExpires &&
        user.oauthLinkExpires >= new Date();
    }
    if (!stepUpOk) {
      throw withAuthFailureReason(
        new UnauthorizedException(
          'Invalid password or email verification code for OAuth link',
        ),
        'oauth_link_step_up_failed',
      );
    }

    if (dto.provider === 'apple') {
      user.appleSub = sub;
    } else {
      user.googleSub = sub;
    }
    user.emailVerified = true;
    user.oauthLinkCode = null;
    user.oauthLinkExpires = null;
    user.oauthLinkProvider = null;
    user.oauthLinkSub = null;
    await this.userRepository.save(user);
    await this.touchLastLogin(user.id);
    // OAuth link is theft-sensitive step-up — revoke stolen refresh chains.
    return this.oauthLoginResponse(user, false, { revokeExisting: true });
  }

  /**
   * Detach Apple/Google from the account after password step-up.
   * Refuses when unlinking would leave the user with no login method.
   */
  async unlinkOAuthProvider(
    userId: string,
    dto: { provider: 'apple' | 'google'; password: string },
  ) {
    const user = await this.userRepository.findOne({ where: { id: userId } });
    if (!user) {
      throw new UnauthorizedException('User not found');
    }
    this.assertAccountAllowsSession(user);

    const hasApple = Boolean(user.appleSub?.trim());
    const hasGoogle = Boolean(user.googleSub?.trim());
    if (dto.provider === 'apple' && !hasApple) {
      throw new BadRequestException('Apple is not linked');
    }
    if (dto.provider === 'google' && !hasGoogle) {
      throw new BadRequestException('Google is not linked');
    }

    const hasPassword = Boolean(user.password?.trim());
    if (!hasPassword) {
      throw withAuthFailureReason(
        new BadRequestException(
          'Set a password before unlinking OAuth; otherwise you could be locked out',
        ),
        'oauth_unlink_needs_password',
      );
    }

    let passwordOk = false;
    try {
      passwordOk = await bcrypt.compare(dto.password, user.password);
    } catch (e) {
      this.logger.warn(
        `oauth unlink bcrypt failed for ${userId}: ${
          e instanceof Error ? e.message : String(e)
        }`,
      );
      passwordOk = false;
    }
    if (!passwordOk) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid password'),
        'oauth_unlink_bad_password',
      );
    }

    // After unlink, must still have password (guaranteed) and/or the other provider.
    if (dto.provider === 'apple') {
      user.appleSub = null;
    } else {
      user.googleSub = null;
    }
    await this.userRepository.save(user);
    // Compromised IdP recovery — kill other refresh tips, mint a fresh pair.
    const tokens = await this.issueTokenPair(userId, { revokeExisting: true });
    return {
      ...tokens,
      user: await this.toPublicUserWithPartnersSafe(user),
      unlinked: dto.provider,
    };
  }

  private async generateTokens(
    userId: string,
    rotateFromJti?: string,
    rtRepo: Repository<RefreshTokenEntity> = this.refreshTokenRepo,
  ) {
    const jti = randomUUID();
    const accessJti = randomUUID();
    const refreshExpiresIn = '7d';
    const expiresAt = new Date(Date.now() + 7 * 24 * 60 * 60 * 1000);

    const [accessToken, refreshToken] = await Promise.all([
      this.jwtService.signAsync(
        { sub: userId, typ: 'access', jti: accessJti },
        { expiresIn: ACCESS_TOKEN_TTL },
      ),
      this.jwtService.signAsync(
        { sub: userId, jti, typ: 'refresh' },
        { expiresIn: refreshExpiresIn },
      ),
    ]);

    await rtRepo.save(
      rtRepo.create({
        jti,
        userId,
        accessJti,
        expiresAt,
        revokedAt: null,
        replacedByJti: null,
      }),
    );

    if (rotateFromJti) {
      // Atomic: only the first concurrent rotator marks the parent revoked.
      // Losers rejoin the tip via performRefreshTokenRotation (grace path).
      await rtRepo.update(
        { jti: rotateFromJti, revokedAt: IsNull() },
        { revokedAt: new Date(), replacedByJti: jti },
      );
    }

    return {
      accessToken,
      refreshToken,
    };
  }

  async revokeAllRefreshTokensForUser(
    userId: string,
    rtRepo: Repository<RefreshTokenEntity> = this.refreshTokenRepo,
  ): Promise<void> {
    await rtRepo
      .createQueryBuilder()
      .update(RefreshTokenEntity)
      .set({ revokedAt: () => 'NOW()' })
      .where('user_id = :userId', { userId })
      .andWhere('revoked_at IS NULL')
      .execute();
  }

  /**
   * Revoke current refresh (or all sessions) and denylist the current access
   * JWT when provided (body or Bearer). Idempotent: invalid/missing tokens
   * still return `{ ok: true }` so clients can clear local storage.
   *
   * Single-device (`allSessions` false): revoke that refresh jti + denylist the
   * provided access jti (or the access jti stored on the refresh tip when the
   * client omits accessToken) and force-close chat sockets bound to it. Does
   * not bump the user-wide access epoch (other devices keep working).
   */
  async logout(dto: {
    refreshToken?: string;
    accessToken?: string;
    allSessions?: boolean;
    pushToken?: string;
  }): Promise<{ ok: true }> {
    const pushToken = dto.pushToken?.trim() || undefined;
    const accessRaw = dto.accessToken?.trim();
    let accessUserId: string | undefined;
    let deniedAccessJti: string | undefined;
    if (accessRaw) {
      const denied = await this.denyAccessTokenBestEffort(accessRaw);
      accessUserId = denied?.userId;
      deniedAccessJti = denied?.jti;
    }

    const raw = dto.refreshToken?.trim();
    if (!raw) {
      if (accessUserId) {
        this.emitAccessRevoke(accessUserId, deniedAccessJti);
        await this.clearDevicePushTokenBestEffort(accessUserId, pushToken);
      }
      return { ok: true };
    }

    let userId: string | undefined;
    let jti: string | undefined;
    try {
      const payload = await this.jwtService.verifyAsync<{
        sub?: string;
        jti?: string;
        typ?: string;
        purpose?: string;
      }>(raw);
      if (
        payload.purpose != null ||
        payload.typ !== 'refresh' ||
        typeof payload.jti !== 'string' ||
        !payload.jti ||
        typeof payload.sub !== 'string' ||
        !payload.sub
      ) {
        if (accessUserId) {
          this.emitAccessRevoke(accessUserId, deniedAccessJti);
          await this.clearDevicePushTokenBestEffort(accessUserId, pushToken);
        }
        return { ok: true };
      }
      userId = payload.sub;
      jti = payload.jti;
    } catch {
      if (accessUserId) {
        this.emitAccessRevoke(accessUserId, deniedAccessJti);
        await this.clearDevicePushTokenBestEffort(accessUserId, pushToken);
      }
      return { ok: true };
    }

    if (dto.allSessions === true) {
      await this.revokeAllRefreshTokensForUser(userId);
      this.emitSessionInvalidate(userId);
      // Revoke all refresh/access sessions, but only drop this device's push
      // binding — other devices keep theirs until their own logout.
      await this.clearDevicePushTokenBestEffort(userId, pushToken);
      return { ok: true };
    }

    // Refresh-only clients: denylist the access jti stored on this tip.
    if (!deniedAccessJti) {
      const fromTip = await this.denyStoredAccessJtiForRefreshTip(userId, jti);
      if (fromTip) {
        deniedAccessJti = fromTip;
        accessUserId = userId;
      }
    }

    await this.refreshTokenRepo.update(
      { jti, userId, revokedAt: IsNull() },
      { revokedAt: new Date() },
    );
    // Single-device: access jti denylist (body / Bearer / tip) + tear down sockets.
    this.emitAccessRevoke(userId, deniedAccessJti);
    // Only this device's push token. registerToken reclaim covers account
    // switch on the same handset when pushToken was omitted by an old client.
    await this.clearDevicePushTokenBestEffort(userId, pushToken);
    return { ok: true };
  }

  /**
   * When logout omits accessToken, denylist the access jti bound to this
   * refresh tip (if still stored). Best-effort / idempotent.
   */
  private async denyStoredAccessJtiForRefreshTip(
    userId: string,
    refreshJti: string,
  ): Promise<string | undefined> {
    try {
      const tip = await this.refreshTokenRepo.findOne({
        where: { jti: refreshJti, userId },
      });
      const accessJti = tip?.accessJti?.trim();
      if (!accessJti) return undefined;
      await this.accessRevoke.denyAccessJti(accessJti, ACCESS_TOKEN_TTL_MS);
      return accessJti;
    } catch {
      return undefined;
    }
  }

  /** Close chat sockets that still hold a denylisted access jti (single-device). */
  private emitAccessRevoke(userId: string, accessJti?: string): void {
    const jti = accessJti?.trim();
    if (!userId?.trim() || !jti) return;
    this.eventEmitter.emit('user.access.revoke', { userId, jti });
  }

  private async clearDevicePushTokenBestEffort(
    userId: string,
    pushToken?: string,
  ): Promise<void> {
    const token = pushToken?.trim();
    if (!token) return;
    try {
      await this.pushService.clearTokensForUserDevices(userId, [token]);
    } catch {
      // ignore — logout must stay idempotent
    }
  }

  /**
   * Best-effort access jti denylist (ignores invalid/expired access tokens).
   * Returns userId+jti when the token is a usable access JWT.
   */
  private async denyAccessTokenBestEffort(
    raw: string,
  ): Promise<{ userId: string; jti: string } | undefined> {
    try {
      const payload = await this.jwtService.verifyAsync<{
        sub?: string;
        jti?: string;
        typ?: string;
        purpose?: string;
        exp?: number;
      }>(raw);
      if (!isAccessJwtPayload(payload)) {
        return undefined;
      }
      let ttlMs = ACCESS_TOKEN_TTL_MS;
      if (typeof payload.exp === 'number' && Number.isFinite(payload.exp)) {
        ttlMs = Math.max(1_000, payload.exp * 1000 - Date.now());
      }
      await this.accessRevoke.denyAccessJti(payload.jti, ttlMs);
      return { userId: payload.sub, jti: payload.jti };
    } catch {
      // ignore — logout must stay idempotent
      return undefined;
    }
  }
}
