import {
  BadRequestException,
  HttpException,
  HttpStatus,
  Inject,
  Injectable,
  ServiceUnavailableException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { CACHE_MANAGER } from '@nestjs/cache-manager';
import { InjectRepository } from '@nestjs/typeorm';
import type { Cache } from 'cache-manager';
import { createHmac, randomBytes, timingSafeEqual } from 'crypto';
import * as fs from 'fs/promises';
import * as path from 'path';
import { Repository } from 'typeorm';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import {
  generatePasswordResetCode,
  hashPasswordResetCode,
  normalizePasswordResetEmail,
  passwordResetCodeMatches,
} from '../auth/auth-password.util';
import { MailService } from '../mail/mail.service';
import { AdminVerificationRequestEntity } from '../admin/entities/admin-verification-request.entity';

const SESSION_TTL_MS = 60 * 60 * 1000; // 1 hour
const PROOF_BIND_TTL_MS = 60 * 60 * 1000;
const OTP_TTL_MS = 15 * 60 * 1000;
/** Cap unbound private proofs per session (anti disk-fill). */
const MAX_PROOFS_PER_SESSION = 1;
/** Orphan GC: delete unbound private proofs older than this. */
const ORPHAN_MAX_AGE_MS = 2 * 60 * 60 * 1000; // 2 hours
/** Per-email OTP session creates (anti inbox spam / credential stuffing). */
const EMAIL_SESSION_LIMIT = 3;
const EMAIL_SESSION_WINDOW_MS = 15 * 60 * 1000;
/** Failed OTP guesses before the session is burned. */
const MAX_OTP_FAILURES = 5;
/** Per-email successful submits (anti listing spam after OTP). */
const EMAIL_SUBMIT_LIMIT = 3;
const EMAIL_SUBMIT_WINDOW_MS = 60 * 60 * 1000;

type SessionRecord = {
  createdAt: number;
  email: string | null;
  emailVerified: boolean;
  otpHash: string | null;
  otpExpiresAt: number | null;
  otpFailures: number;
  /** Optional hashed client binding (IP); mismatch fails closed. */
  clientBind: string | null;
};

/**
 * Unauth partner-proof uploads must present a short-lived registration session
 * token with email OTP verified before proof bytes land on disk. Proofs are
 * bound to that session so submit cannot claim arbitrary files, and orphan GC
 * limits junk disk fill (skips files still referenced by verification rows).
 */
@Injectable()
export class PartnerRegistrationSessionService {
  private readonly secret: string;
  private readonly proofDir: string;

  constructor(
    private readonly configService: ConfigService,
    private readonly mailService: MailService,
    @Inject(CACHE_MANAGER) private readonly cache: Cache,
    @InjectRepository(AdminVerificationRequestEntity)
    private readonly verificationRepo: Repository<AdminVerificationRequestEntity>,
  ) {
    this.secret = resolveJwtSecret(this.configService);
    this.proofDir = path.join(
      process.cwd(),
      'uploads',
      'private',
      'partner-proofs',
    );
  }

  /**
   * Stable binding key for a registration session (prefer real client IP).
   * Empty / unknown → null (no bind; still email-OTP gated).
   */
  static clientBindFromIp(ip: string | undefined | null): string | null {
    const raw = String(ip ?? '')
      .trim()
      .toLowerCase();
    if (!raw || raw === '::1' || raw === '127.0.0.1' || raw === 'unknown') {
      return null;
    }
    // Strip IPv6 zone / port wrappers.
    const cleaned = raw.replace(/^\[|\]$/g, '').split('%')[0] || raw;
    return createHmac('sha256', 'partner-reg-client-bind-v1')
      .update(cleaned, 'utf8')
      .digest('base64url')
      .slice(0, 32);
  }

  async createSession(
    emailRaw?: string,
    opts?: { clientBind?: string | null },
  ): Promise<{
    sessionToken: string;
    expiresAt: string;
    expiresInSec: number;
    emailBound: boolean;
    otpRequired: boolean;
    otpSent: boolean;
    /** Dev-only when SMTP is off. */
    otpCode?: string;
  }> {
    // Email OTP is mandatory for every registration/claim submit — refuse
    // anonymous HMAC sessions that previously allowed unverified spam claims.
    const trimmedEmail = emailRaw?.trim() ?? '';
    const email = trimmedEmail
      ? normalizePasswordResetEmail(trimmedEmail)
      : null;
    if (!email || !email.includes('@')) {
      throw new BadRequestException('Valid email required');
    }

    await this.assertEmailSessionBudget(email);

    const sessionId = randomBytes(24).toString('base64url');
    const exp = Date.now() + SESSION_TTL_MS;
    const sig = this.signSession(sessionId, exp);
    const sessionToken = `${sessionId}.${exp}.${sig}`;

    const otpCodePlain = generatePasswordResetCode();
    const otpHash = hashPasswordResetCode(otpCodePlain, this.secret);
    const otpExpiresAt = Date.now() + OTP_TTL_MS;
    let otpSent = false;
    const smtpConfigured = this.mailService.isSmtpConfigured();
    const isDevelopment =
      this.configService.get<string>('NODE_ENV') === 'development';
    if (smtpConfigured) {
      try {
        otpSent = await this.mailService.sendSecurityCode({
          to: email,
          code: otpCodePlain,
          purpose: 'partner_registration',
          validMinutes: 15,
        });
      } catch {
        otpSent = false;
      }
      // Fail closed — do not leave a live OTP hash when delivery failed
      // (otpSent:false + otpRequired would look like "check your inbox").
      if (!otpSent) {
        throw new ServiceUnavailableException(
          'Unable to send verification email right now. Try again later.',
        );
      }
    } else if (isDevelopment) {
      // Code returned in response for local testing.
      otpSent = false;
    } else {
      throw new BadRequestException(
        'Email verification is temporarily unavailable; try again later',
      );
    }

    const clientBind =
      typeof opts?.clientBind === 'string' && opts.clientBind.trim()
        ? opts.clientBind.trim()
        : null;

    await this.cache.set(
      this.sessionKey(sessionId),
      {
        createdAt: Date.now(),
        email,
        emailVerified: false,
        otpHash,
        otpExpiresAt,
        otpFailures: 0,
        clientBind,
      } satisfies SessionRecord,
      SESSION_TTL_MS,
    );
    // Separate counter — never reset when a session slot is missing (fail-closed).
    await this.cache.set(this.proofCountKey(sessionId), 0, SESSION_TTL_MS);
    await this.bumpEmailSessionBudget(email);

    void this.gcOrphanProofs();

    const exposeDevCode =
      isDevelopment && !this.mailService.isSmtpConfigured() && otpCodePlain;

    return {
      sessionToken,
      expiresAt: new Date(exp).toISOString(),
      expiresInSec: Math.floor(SESSION_TTL_MS / 1000),
      emailBound: true,
      otpRequired: true,
      otpSent,
      ...(exposeDevCode ? { otpCode: otpCodePlain } : {}),
    };
  }

  async verifySessionOtp(
    sessionToken: string | undefined,
    codeRaw: string | undefined,
    opts?: { clientBind?: string | null },
  ): Promise<{ verified: true }> {
    const sessionId = this.parseAndVerifyToken(sessionToken);
    const rec = await this.requireSessionRecord(sessionId);
    this.assertClientBind(rec, opts?.clientBind);
    if (!rec.email || !rec.otpHash || !rec.otpExpiresAt) {
      throw new BadRequestException(
        'No email OTP pending for this registration session',
      );
    }
    if (rec.emailVerified) {
      return { verified: true };
    }
    if (rec.otpExpiresAt < Date.now()) {
      throw new UnauthorizedException('Registration email code expired');
    }
    if (!passwordResetCodeMatches(codeRaw ?? '', rec.otpHash, this.secret)) {
      rec.otpFailures = (rec.otpFailures ?? 0) + 1;
      if (rec.otpFailures >= MAX_OTP_FAILURES) {
        // Burn the session — force a fresh email OTP round.
        await this.cache.del(this.sessionKey(sessionId));
        throw new UnauthorizedException(
          'Too many invalid codes; start a new registration session',
        );
      }
      await this.cache.set(this.sessionKey(sessionId), rec, SESSION_TTL_MS);
      throw new UnauthorizedException('Invalid registration email code');
    }
    rec.emailVerified = true;
    rec.otpHash = null;
    rec.otpExpiresAt = null;
    rec.otpFailures = 0;
    await this.cache.set(this.sessionKey(sessionId), rec, SESSION_TTL_MS);
    return { verified: true };
  }

  /** Verify token shape + HMAC + cache presence (fail-closed). */
  async assertValidSession(sessionToken: string | undefined): Promise<string> {
    const sessionId = this.parseAndVerifyToken(sessionToken);
    await this.requireSessionRecord(sessionId);
    return sessionId;
  }

  /**
   * Proof upload: session must have a verified email OTP (stronger binding
   * than a bare HMAC session token).
   */
  async assertEmailVerifiedForProof(
    sessionToken: string | undefined,
    opts?: { clientBind?: string | null },
  ): Promise<string> {
    const sessionId = this.parseAndVerifyToken(sessionToken);
    const rec = await this.requireSessionRecord(sessionId);
    this.assertClientBind(rec, opts?.clientBind);
    if (!rec.email || !rec.emailVerified) {
      throw new UnauthorizedException(
        'Verify email OTP before uploading a proof (POST /v1/partner-registrations/session with email, then /session/verify-otp)',
      );
    }
    return sessionId;
  }

  async bindProofToSession(
    sessionToken: string | undefined,
    filename: string,
    opts?: { clientBind?: string | null },
  ): Promise<void> {
    const sessionId = await this.assertEmailVerifiedForProof(
      sessionToken,
      opts,
    );
    const countKey = this.proofCountKey(sessionId);
    const raw = await this.cache.get<number>(countKey);
    const count = typeof raw === 'number' && Number.isFinite(raw) ? raw : 0;
    if (count >= MAX_PROOFS_PER_SESSION) {
      throw new BadRequestException(
        `At most ${MAX_PROOFS_PER_SESSION} proof upload per registration session`,
      );
    }
    await this.cache.set(countKey, count + 1, SESSION_TTL_MS);
    await this.cache.set(
      this.proofBindKey(filename),
      sessionId,
      PROOF_BIND_TTL_MS,
    );
  }

  /**
   * On submit: always require email-OTP-verified session matching contactEmail
   * (blocks anonymous HMAC spam / forged claims). When a proof URL is present,
   * also require the same session bound the uploaded file.
   */
  async assertProofOwnedBySession(
    sessionToken: string | undefined,
    proofFilename: string | null,
    contactEmail?: string,
    opts?: { clientBind?: string | null },
  ): Promise<void> {
    const sessionId = await this.assertEmailVerifiedForProof(
      sessionToken,
      opts,
    );
    const rec = await this.requireSessionRecord(sessionId);
    const want = normalizePasswordResetEmail(contactEmail ?? '');
    if (!want || !want.includes('@') || !rec.email || rec.email !== want) {
      throw new BadRequestException(
        'Registration session email must match contactEmail',
      );
    }
    await this.assertEmailSubmitBudget(want);
    if (!proofFilename) {
      await this.bumpEmailSubmitBudget(want);
      return;
    }
    const bound = await this.cache.get<string>(
      this.proofBindKey(proofFilename),
    );
    if (!bound || bound !== sessionId) {
      throw new BadRequestException(
        'Proof was not uploaded for this registration session',
      );
    }
    await this.bumpEmailSubmitBudget(want);
  }

  /**
   * Delete private proofs older than ORPHAN_MAX_AGE with no active session bind
   * and no admin verification document reference.
   */
  async gcOrphanProofs(): Promise<number> {
    let removed = 0;
    try {
      const entries = await fs.readdir(this.proofDir, { withFileTypes: true });
      const cutoff = Date.now() - ORPHAN_MAX_AGE_MS;
      const referenced = await this.loadReferencedProofNames();
      for (const ent of entries) {
        if (!ent.isFile()) continue;
        if (!/^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf)$/i.test(ent.name)) continue;
        const fp = path.join(this.proofDir, ent.name);
        try {
          const st = await fs.stat(fp);
          if (st.mtimeMs > cutoff) continue;
          const bound = await this.cache.get<string>(
            this.proofBindKey(ent.name),
          );
          // Still bound to an active session — keep.
          if (bound) continue;
          // Submitted / pending review — keep.
          if (referenced.has(ent.name.toLowerCase())) continue;
          await fs.unlink(fp);
          removed += 1;
        } catch {
          // ignore per-file errors
        }
      }
    } catch {
      // dir missing
    }
    return removed;
  }

  private async loadReferencedProofNames(): Promise<Set<string>> {
    const set = new Set<string>();
    try {
      const rows = await this.verificationRepo
        .createQueryBuilder('r')
        .select(`r.documents->>'proofDocumentUrl'`, 'url')
        .where(
          `(r.documents->>'proofDocumentUrl' LIKE :priv OR r.documents->>'proofDocumentUrl' LIKE :legacy)`,
          {
            priv: '%/partner-registrations/proofs/%',
            legacy: '%/api/media/files/%',
          },
        )
        .getRawMany<{ url: string | null }>();
      for (const row of rows) {
        const raw = (row.url || '').trim();
        if (!raw) continue;
        const m = raw.match(
          /\/(?:api\/v1\/partner-registrations\/proofs|api\/media\/files)\/([a-f0-9-]{36}\.(jpe?g|png|webp|pdf))/i,
        );
        if (m?.[1]) set.add(m[1].toLowerCase());
      }
    } catch {
      // table missing — skip GC rather than deleting everything
    }
    return set;
  }

  /**
   * Load session record. HMAC-valid tokens with a missing cache slot fail
   * closed (no empty recreate) so OTP / email bind cannot be skipped after
   * Redis eviction or deliberate slot wipe.
   */
  private async requireSessionRecord(sessionId: string): Promise<SessionRecord> {
    const existing = await this.cache.get<SessionRecord>(
      this.sessionKey(sessionId),
    );
    if (!existing) {
      throw new UnauthorizedException(
        'Registration session expired; start a new session',
      );
    }
    // Back-compat for in-flight sessions created before otpFailures/clientBind.
    if (typeof existing.otpFailures !== 'number') {
      existing.otpFailures = 0;
    }
    if (existing.clientBind === undefined) {
      existing.clientBind = null;
    }
    return existing;
  }

  private assertClientBind(
    rec: SessionRecord,
    presented: string | null | undefined,
  ): void {
    const want = rec.clientBind;
    if (!want) return;
    const got = typeof presented === 'string' ? presented.trim() : '';
    if (!got || got !== want) {
      throw new UnauthorizedException(
        'Registration session client mismatch; start a new session',
      );
    }
  }

  private async assertEmailSessionBudget(email: string): Promise<void> {
    const key = this.emailSessionBudgetKey(email);
    const raw = await this.cache.get<number>(key);
    const count = typeof raw === 'number' && Number.isFinite(raw) ? raw : 0;
    if (count >= EMAIL_SESSION_LIMIT) {
      throw new HttpException(
        {
          message:
            'Too many verification emails for this address; try again later',
          code: 'partner_reg_email_rate_limited',
        },
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
  }

  private async bumpEmailSessionBudget(email: string): Promise<void> {
    const key = this.emailSessionBudgetKey(email);
    const raw = await this.cache.get<number>(key);
    const count = typeof raw === 'number' && Number.isFinite(raw) ? raw : 0;
    await this.cache.set(key, count + 1, EMAIL_SESSION_WINDOW_MS);
  }

  private async assertEmailSubmitBudget(email: string): Promise<void> {
    const key = this.emailSubmitBudgetKey(email);
    const raw = await this.cache.get<number>(key);
    const count = typeof raw === 'number' && Number.isFinite(raw) ? raw : 0;
    if (count >= EMAIL_SUBMIT_LIMIT) {
      throw new HttpException(
        {
          message:
            'Too many partner applications for this email; try again later',
          code: 'partner_reg_submit_rate_limited',
        },
        HttpStatus.TOO_MANY_REQUESTS,
      );
    }
  }

  private async bumpEmailSubmitBudget(email: string): Promise<void> {
    const key = this.emailSubmitBudgetKey(email);
    const raw = await this.cache.get<number>(key);
    const count = typeof raw === 'number' && Number.isFinite(raw) ? raw : 0;
    await this.cache.set(key, count + 1, EMAIL_SUBMIT_WINDOW_MS);
  }

  private sessionKey(sessionId: string): string {
    return `partner-reg-session:${sessionId}`;
  }

  private proofCountKey(sessionId: string): string {
    return `partner-reg-proof-count:${sessionId}`;
  }

  private proofBindKey(filename: string): string {
    return `partner-reg-proof:${filename.toLowerCase()}`;
  }

  private emailSessionBudgetKey(email: string): string {
    return `partner-reg-email-session:${email}`;
  }

  private emailSubmitBudgetKey(email: string): string {
    return `partner-reg-email-submit:${email}`;
  }

  private signSession(sessionId: string, exp: number): string {
    return createHmac('sha256', this.secret)
      .update(`partner-reg-session:v1:${sessionId}:${exp}`, 'utf8')
      .digest('base64url');
  }

  private parseAndVerifyToken(sessionToken: string | undefined): string {
    const raw = String(sessionToken ?? '').trim();
    if (!raw) {
      throw new UnauthorizedException(
        'Registration session required (call POST /v1/partner-registrations/session first)',
      );
    }
    const parts = raw.split('.');
    if (parts.length !== 3) {
      throw new UnauthorizedException('Invalid registration session token');
    }
    const [sessionId, expStr, sig] = parts;
    const exp = parseInt(expStr, 10);
    if (!sessionId || !Number.isFinite(exp) || exp < Date.now()) {
      throw new UnauthorizedException('Registration session expired');
    }
    const expected = this.signSession(sessionId, exp);
    try {
      const a = Buffer.from(sig, 'utf8');
      const b = Buffer.from(expected, 'utf8');
      if (a.length !== b.length || !timingSafeEqual(a, b)) {
        throw new UnauthorizedException('Invalid registration session token');
      }
    } catch (e) {
      if (e instanceof UnauthorizedException) throw e;
      throw new UnauthorizedException('Invalid registration session token');
    }
    return sessionId;
  }
}
