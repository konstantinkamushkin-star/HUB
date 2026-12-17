import { ApiPropertyOptional } from '@nestjs/swagger';
import {
  IsEmail,
  IsObject,
  IsOptional,
  IsString,
  MaxLength,
  MinLength,
} from 'class-validator';

export class UpdateProfileDto {
  @ApiPropertyOptional({
    description:
      'Request login email change. Does not apply immediately — a verification code is sent to the new address; confirm via POST /auth/email/confirm.',
  })
  @IsOptional()
  @IsEmail()
  @MaxLength(255)
  email?: string;

  @ApiPropertyOptional({ maxLength: 80 })
  @IsOptional()
  @IsString()
  @MinLength(1)
  @MaxLength(80)
  firstName?: string;

  @ApiPropertyOptional({ maxLength: 80, description: 'Empty string clears the last name.' })
  @IsOptional()
  @IsString()
  @MaxLength(80)
  lastName?: string;

  @ApiPropertyOptional({ maxLength: 40 })
  @IsOptional()
  @IsString()
  @MaxLength(40)
  phone?: string;

  @ApiPropertyOptional()
  @IsOptional()
  @IsString()
  @MaxLength(4000)
  bio?: string;

  @ApiPropertyOptional({ example: 'en', maxLength: 16 })
  @IsOptional()
  @IsString()
  @MaxLength(16)
  language?: string;

  @ApiPropertyOptional({ maxLength: 500 })
  @IsOptional()
  @IsString()
  @MaxLength(500)
  avatarUrl?: string;

  @ApiPropertyOptional({ example: 'US', maxLength: 8 })
  @IsOptional()
  @IsString()
  @MaxLength(8)
  countryCode?: string;

  @ApiPropertyOptional({
    description:
      'Extended diver profile (arbitrary JSON object); merged shallowly per top-level key; nested plain objects are deep-merged. ' +
      '`privacy`, `notificationSettings` (+ revs), and gear-kit rev fields are stripped — use PATCH /users/me/settings/privacy|notifications. ' +
      'When writing `savedGearProfiles`, send `expectedSavedGearProfilesRev` matching the last `/auth/me` value (server returns `savedGearProfilesRev` + `savedGearProfilesUpdatedAt`). Mismatch → 409 stale; reload and rebase. ' +
      'When writing `emergency` (contact / medical notes), send `expectedEmergencyRev` matching `/auth/me` (`emergencyRev` + `emergencyUpdatedAt`); mismatch → 409 `EMERGENCY_STALE`. ' +
      'When writing `adminDashboardLayout`, send `expectedAdminDashboardLayoutRev` matching `/auth/me`; mismatch → 409 `ADMIN_DASHBOARD_LAYOUT_STALE`.',
  })
  @IsOptional()
  @IsObject()
  diverProfile?: Record<string, unknown>;
}
