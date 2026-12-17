import { ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsInt, IsOptional, Min } from 'class-validator';
import { Type } from 'class-transformer';

export class UpdateNotificationSettingsDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  pushNotifications?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  bookingReminders?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  friendActivity?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  newMessages?: boolean;

  /**
   * Must match `diverProfile.notificationSettingsRev` from `/auth/me`.
   * Required once server rev > 0; mismatch → 409 NOTIFICATION_SETTINGS_STALE.
   */
  @ApiPropertyOptional()
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  expectedNotificationSettingsRev?: number;
}
