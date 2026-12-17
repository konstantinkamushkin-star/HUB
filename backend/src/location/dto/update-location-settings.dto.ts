import { ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsInt, IsOptional, Min } from 'class-validator';
import { Type } from 'class-transformer';

export class UpdateLocationSettingsDto {
  /**
   * Prefer PATCH /users/me/settings/privacy for shareLocation.
   * When set here, requires expectedPrivacySettingsRev (same concurrency as privacy).
   */
  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  shareLocation?: boolean;

  @ApiPropertyOptional({
    description: 'Also sets diver_profile.lookingForBuddy when provided',
  })
  @IsOptional()
  @IsBoolean()
  discoverableNearby?: boolean;

  /**
   * Required when `shareLocation` is present and privacySettingsRev > 0.
   * Mismatch → 409 PRIVACY_SETTINGS_STALE.
   */
  @ApiPropertyOptional()
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  expectedPrivacySettingsRev?: number;
}
