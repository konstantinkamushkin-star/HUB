import { ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsInt, IsObject, IsOptional, Min } from 'class-validator';
import { Type } from 'class-transformer';

export class UpdatePrivacySettingsDto {
  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  shareLocation?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  publicProfile?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  showInFriendSearch?: boolean;

  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  shareLogbook?: boolean;

  /**
   * Field-visibility flags stored in `diverProfile.privacy` (showProfilePhoto, etc.).
   * Do not PATCH these via `/auth/me` — stripped there; write here under privacySettingsRev.
   */
  @ApiPropertyOptional({
    description:
      'Partial diverProfile.privacy map (boolean show* keys). Merged into existing privacy JSON.',
  })
  @IsOptional()
  @IsObject()
  profilePrivacy?: Record<string, unknown>;

  /**
   * Must match `privacySettingsRev` from `/auth/me` (or prior privacy PATCH).
   * Required once server rev > 0; mismatch → 409 PRIVACY_SETTINGS_STALE.
   */
  @ApiPropertyOptional()
  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(0)
  expectedPrivacySettingsRev?: number;
}
