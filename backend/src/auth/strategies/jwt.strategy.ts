import { Injectable, UnauthorizedException } from '@nestjs/common';
import { PassportStrategy } from '@nestjs/passport';
import { ExtractJwt, Strategy } from 'passport-jwt';
import { ConfigService } from '@nestjs/config';
import { InjectRepository } from '@nestjs/typeorm';
import { Repository } from 'typeorm';
import { User } from '../../users/entities/user.entity';
import { UserAccountStatus } from '../../common/statuses';
import { AccessTokenRevokeService } from '../access-token-revoke.service';
import { isAccessJwtPayload } from '../access-jwt-payload.util';
import { resolveJwtSecret } from '../jwt-secret.util';

@Injectable()
export class JwtStrategy extends PassportStrategy(Strategy) {
  constructor(
    private configService: ConfigService,
    @InjectRepository(User)
    private userRepository: Repository<User>,
    private readonly accessRevoke: AccessTokenRevokeService,
  ) {
    super({
      jwtFromRequest: ExtractJwt.fromAuthHeaderAsBearerToken(),
      ignoreExpiration: false,
      secretOrKey: resolveJwtSecret(configService),
    });
  }

  async validate(payload: {
    sub?: string;
    typ?: string;
    jti?: string;
    purpose?: string;
    iat?: number;
  }) {
    // Access tokens only: require typ:access. Reject refresh, admin pre-2FA /
    // enroll purpose tokens, and legacy typ-less access JWTs (15m TTL; no grace).
    if (!isAccessJwtPayload(payload)) {
      throw new UnauthorizedException('Invalid token');
    }

    if (
      await this.accessRevoke.isAccessRevoked({
        userId: payload.sub,
        jti: typeof payload.jti === 'string' ? payload.jti : undefined,
        iat: typeof payload.iat === 'number' ? payload.iat : undefined,
      })
    ) {
      throw new UnauthorizedException('Token revoked');
    }

    const user = await this.userRepository.findOne({
      where: { id: payload.sub },
    });

    if (!user) {
      throw new UnauthorizedException('User not found');
    }
    if (user.deletedAt || user.accountStatus === UserAccountStatus.DELETED) {
      throw new UnauthorizedException('Account is deleted');
    }
    if (
      user.accountStatus === UserAccountStatus.SUSPENDED ||
      user.accountStatus === UserAccountStatus.BANNED ||
      user.accountStatus === UserAccountStatus.MERGED
    ) {
      throw new UnauthorizedException('Account is not allowed to sign in');
    }

    return {
      sub: user.id,
      email: user.email,
      role: user.role,
      mustChangePassword: user.mustChangePassword === true,
      adminTotpEnabled: user.adminTotpEnabled === true,
    };
  }
}
