import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException,
  UnauthorizedException,
} from '@nestjs/common';
import { ConfigService } from '@nestjs/config';
import { JwtService } from '@nestjs/jwt';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import * as bcrypt from 'bcryptjs';
import { generateSecret, generateURI, verifySync } from 'otplib';
import { User } from '../users/entities/user.entity';
import {
  ADMIN_PRE_2FA_PURPOSE,
  ADMIN_TOTP_ENROLL_PURPOSE,
  AuthService,
  serializePublicUser,
} from './auth.service';
import { LoginDto } from './dto/login.dto';
import { isAdminRole } from './rbac/admin-roles';
import { withAuthFailureReason } from './auth-failure';
import { resolveJwtSecret } from './jwt-secret.util';
import { withSignedAvatar } from '../media/sign-avatar-url';

/**
 * Admin portal TOTP policy
 * ------------------------
 * Password alone never mints an admin session. Enrolled staff get a short-lived
 * pre-2FA challenge; unenrolled staff (including first SUPER_ADMIN bring-up)
 * get `admin_totp_enroll` and must complete
 * POST /auth/admin/totp/enroll/setup + confirm before tokens are issued.
 *
 * Privileged admin routes also require `adminTotpEnabled` on the JWT principal
 * (see PermissionsGuard) so legacy password-only sessions cannot stay privileged.
 */
@Injectable()
export class AdminPortalAuthService {
  constructor(
    private readonly authService: AuthService,
    private readonly jwtService: JwtService,
    private readonly configService: ConfigService,
    @InjectRepository(User)
    private readonly usersRepo: Repository<User>,
  ) {}

  /** Admin UI loads avatars; private paths need a fresh HMAC. */
  private signedPublicUser(user: User) {
    return withSignedAvatar(
      serializePublicUser(user),
      resolveJwtSecret(this.configService),
    );
  }

  async adminLogin(dto: LoginDto) {
    const user = await this.authService.validateCredentials(dto.email, dto.password);
    if (!isAdminRole(user.role)) {
      throw withAuthFailureReason(
        new ForbiddenException('Admin access only'),
        'not_admin',
      );
    }

    if (this.authService.needsAdminTwoFactor(user)) {
      const challenge = await this.authService.issueAdminPre2faChallenge(user);
      return {
        ...challenge,
        user: this.signedPublicUser(user),
      };
    }

    // Unenrolled staff (incl. first SUPER_ADMIN): enroll before any session.
    const enrollToken = await this.issueTotpEnrollToken(user.id);
    return {
      requiresTotpEnrollment: true as const,
      enrollToken,
      user: this.signedPublicUser(user),
    };
  }

  async verifyAdmin2fa(preAuthToken: string, code: string) {
    let payload: { sub: string; purpose?: string };
    try {
      payload = this.jwtService.verify(preAuthToken) as { sub: string; purpose?: string };
    } catch {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid or expired pre-auth token'),
        'invalid_pre_auth_token',
      );
    }
    if (payload.purpose !== ADMIN_PRE_2FA_PURPOSE) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid token purpose'),
        'invalid_token_purpose',
      );
    }

    const user = await this.usersRepo.findOne({ where: { id: payload.sub } });
    if (!user || !isAdminRole(user.role)) {
      throw withAuthFailureReason(
        new UnauthorizedException('User not found'),
        'user_not_found',
      );
    }
    if (!user.adminTotpSecret || !user.adminTotpEnabled) {
      throw withAuthFailureReason(
        new BadRequestException('Two-factor authentication is not enabled'),
        '2fa_not_enabled',
      );
    }

    const totpOk = verifySync({ secret: user.adminTotpSecret, token: code });
    if (!totpOk.valid) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid verification code'),
        'invalid_2fa_code',
      );
    }

    await this.authService.touchLastLogin(user.id);
    // Completing password+TOTP login — revoke prior refresh family.
    const tokens = await this.authService.issueTokenPair(user.id, {
      revokeExisting: true,
    });
    return {
      ...tokens,
      user: this.signedPublicUser(user),
    };
  }

  async beginTotpSetup(userId: string) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user || !isAdminRole(user.role)) {
      throw new ForbiddenException('Admin access only');
    }
    if (user.adminTotpEnabled) {
      throw new BadRequestException('Two-factor authentication is already enabled');
    }

    let secret = user.adminTotpSecret;
    if (!secret) {
      secret = generateSecret();
      user.adminTotpSecret = secret;
      await this.usersRepo.save(user);
    }

    const otpauthUrl = generateURI({
      issuer: 'DiveHub Admin',
      label: user.email,
      secret,
    });
    return { secret, otpauthUrl };
  }

  async confirmTotpSetup(userId: string, code: string) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user?.adminTotpSecret) {
      throw new BadRequestException('Run TOTP setup first');
    }
    if (user.adminTotpEnabled) {
      return { enabled: true };
    }

    const totpOk = verifySync({ secret: user.adminTotpSecret, token: code });
    if (!totpOk.valid) {
      throw new UnauthorizedException('Invalid verification code');
    }
    user.adminTotpEnabled = true;
    await this.usersRepo.save(user);
    return { enabled: true };
  }

  /** Post-bootstrap enroll path using short-lived enrollToken (no session yet). */
  async beginTotpEnrollWithToken(enrollToken: string) {
    const userId = await this.verifyTotpEnrollToken(enrollToken);
    return this.beginTotpSetup(userId);
  }

  /** Confirm enroll token TOTP and mint a full admin session. */
  async confirmTotpEnrollWithToken(enrollToken: string, code: string) {
    const userId = await this.verifyTotpEnrollToken(enrollToken);
    await this.confirmTotpSetup(userId, code);
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user || !isAdminRole(user.role)) {
      throw new UnauthorizedException('User not found');
    }
    await this.authService.touchLastLogin(user.id);
    const tokens = await this.authService.issueTokenPair(user.id, {
      revokeExisting: true,
    });
    return {
      ...tokens,
      user: this.signedPublicUser(user),
    };
  }

  async disableTotp(userId: string, password: string, code?: string) {
    const user = await this.usersRepo.findOne({ where: { id: userId } });
    if (!user) {
      throw new NotFoundException('User not found');
    }
    if (!user.password) {
      throw new BadRequestException('Password not set');
    }
    const valid = await bcrypt.compare(password, user.password);
    if (!valid) {
      throw new UnauthorizedException('Invalid password');
    }
    // When 2FA is on, require a current TOTP code — password alone is not enough.
    if (user.adminTotpEnabled && user.adminTotpSecret) {
      const trimmed = String(code ?? '').trim();
      if (!trimmed) {
        throw withAuthFailureReason(
          new UnauthorizedException('TOTP code required to disable 2FA'),
          'invalid_2fa_code',
        );
      }
      const totpOk = verifySync({ secret: user.adminTotpSecret, token: trimmed });
      // verifySync returns `{ valid }` — object is always truthy; check `.valid`.
      if (!totpOk.valid) {
        throw withAuthFailureReason(
          new UnauthorizedException('Invalid TOTP code'),
          'invalid_2fa_code',
        );
      }
    }
    user.adminTotpSecret = null;
    user.adminTotpEnabled = false;
    await this.usersRepo.save(user);
    // Drop refresh + access so password-only cannot keep privileged access.
    await this.authService.revokeAllRefreshTokensForUser(user.id);
    this.authService.emitSessionInvalidate(user.id);
    return { disabled: true };
  }

  private async issueTotpEnrollToken(userId: string): Promise<string> {
    return this.jwtService.signAsync(
      { sub: userId, purpose: ADMIN_TOTP_ENROLL_PURPOSE },
      { expiresIn: '15m' },
    );
  }

  private async verifyTotpEnrollToken(enrollToken: string): Promise<string> {
    let payload: { sub?: string; purpose?: string };
    try {
      payload = this.jwtService.verify(enrollToken) as {
        sub?: string;
        purpose?: string;
      };
    } catch {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid or expired enroll token'),
        'invalid_enroll_token',
      );
    }
    if (
      payload.purpose !== ADMIN_TOTP_ENROLL_PURPOSE ||
      typeof payload.sub !== 'string' ||
      !payload.sub
    ) {
      throw withAuthFailureReason(
        new UnauthorizedException('Invalid token purpose'),
        'invalid_token_purpose',
      );
    }
    return payload.sub;
  }
}
