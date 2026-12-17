import { ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsOptional, IsString, MinLength } from 'class-validator';

export class LogoutDto {
  @ApiPropertyOptional({
    description:
      'Current refresh JWT. When set, that jti is revoked (or the whole family if allSessions).',
  })
  @IsOptional()
  @IsString()
  refreshToken?: string;

  @ApiPropertyOptional({
    description:
      'Current access JWT (preferred). Its jti is denylisted so it cannot be used until expiry. Clients should always send this; if omitted on single-device logout, the server denylists the access jti stored on the refresh tip when present.',
  })
  @IsOptional()
  @IsString()
  accessToken?: string;

  @ApiPropertyOptional({
    description:
      'When true, revoke every refresh row for the user (all devices) and invalidate access tokens minted before logout. Default false = current refresh + access denylist (body/Bearer or tip-stored access jti) only. Push tokens are never wiped for other devices — pass pushToken for this device.',
  })
  @IsOptional()
  @IsBoolean()
  allSessions?: boolean;

  @ApiPropertyOptional({
    description:
      'FCM/APNs token for this device only. When set, that push binding is removed; other devices keep theirs.',
  })
  @IsOptional()
  @IsString()
  @MinLength(10)
  pushToken?: string;
}
