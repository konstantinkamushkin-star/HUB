import { Module, forwardRef } from '@nestjs/common';
import { APP_INTERCEPTOR } from '@nestjs/core';
import { JwtModule } from '@nestjs/jwt';
import { PassportModule } from '@nestjs/passport';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { TypeOrmModule } from '@nestjs/typeorm';
import { AuthService } from './auth.service';
import { AuthController } from './auth.controller';
import { AdminPortalAuthController } from './admin-portal-auth.controller';
import { AdminPortalAuthService } from './admin-portal-auth.service';
import { JwtStrategy } from './strategies/jwt.strategy';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { RefreshTokenEntity } from './entities/refresh-token.entity';
import { PermissionsGuard } from './rbac/permissions.guard';
import { MailModule } from '../mail/mail.module';
import { AnalyticsModule } from '../analytics/analytics.module';
import { AuthFailureInterceptor } from './auth-failure.interceptor';
import { AccessTokenRevokeService } from './access-token-revoke.service';
import { resolveJwtSecret } from './jwt-secret.util';
import { PushModule } from '../push/push.module';
import { MediaModule } from '../media/media.module';
import { RuAccountsModule } from '../ru-accounts/ru-accounts.module';

@Module({
  imports: [
    MailModule,
    // Analytics ingest needs AccessTokenRevokeService — forwardRef breaks the cycle.
    forwardRef(() => AnalyticsModule),
    PushModule,
    // MediaModule also imports AuthModule (JwtAuthGuard) — forwardRef breaks the cycle
    // so /auth/me can on-read migrate legacy public avatars via MediaService.
    forwardRef(() => MediaModule),
    RuAccountsModule,
    TypeOrmModule.forFeature([
      User,
      DiveCenterEntity,
      ShopEntity,
      RefreshTokenEntity,
    ]),
    PassportModule,
    JwtModule.registerAsync({
      imports: [ConfigModule],
      useFactory: (configService: ConfigService) => {
        return {
          secret: resolveJwtSecret(configService),
          // Время жизни задаём только в AuthService.generateTokens, чтобы не дублировать signOptions (иногда даёт 500 при логине).
        };
      },
      inject: [ConfigService],
    }),
  ],
  controllers: [AuthController, AdminPortalAuthController],
  providers: [
    AuthService,
    AdminPortalAuthService,
    AccessTokenRevokeService,
    JwtStrategy,
    PermissionsGuard,
    {
      provide: APP_INTERCEPTOR,
      useClass: AuthFailureInterceptor,
    },
  ],
  exports: [
    AuthService,
    AccessTokenRevokeService,
    JwtModule,
    PassportModule,
  ],
})
export class AuthModule {}
