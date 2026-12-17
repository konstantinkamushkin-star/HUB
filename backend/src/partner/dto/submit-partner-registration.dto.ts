import { Type } from 'class-transformer';
import {
  IsEmail,
  IsIn,
  IsNumber,
  IsOptional,
  IsString,
  IsBoolean,
  Equals,
  Max,
  MaxLength,
  Min,
  MinLength,
  ValidateIf,
} from 'class-validator';

export class SubmitPartnerRegistrationDto {
  @IsIn(['dive_center', 'shop'])
  kind: 'dive_center' | 'shop';

  @IsString()
  @MinLength(2)
  @MaxLength(255)
  name: string;

  @IsOptional()
  @IsString()
  @MaxLength(4000)
  description?: string;

  @IsEmail()
  contactEmail: string;

  @IsString()
  @MinLength(5)
  @MaxLength(50)
  contactPhone: string;

  @IsString()
  @MinLength(2)
  @MaxLength(100)
  country: string;

  @IsString()
  @MinLength(2)
  @MaxLength(100)
  city: string;

  @IsOptional()
  @IsString()
  @MaxLength(500)
  address?: string;

  @IsOptional()
  @IsString()
  @MaxLength(255)
  website?: string;

  /**
   * Honeypot (captcha-lite): real UIs leave this empty. Bots that fill
   * "company website" / fax fields get a fake success without creating rows.
   */
  @IsOptional()
  @IsString()
  @MaxLength(255)
  companyUrl?: string;

  @ValidateIf((o: SubmitPartnerRegistrationDto) => o.kind === 'shop' && !o.claimShopId)
  @IsOptional()
  @IsIn(['offline', 'online'])
  shopType?: 'offline' | 'online';

  @ValidateIf(
    (o: SubmitPartnerRegistrationDto) =>
      !o.claimDiveCenterId &&
      !o.claimShopId &&
      (o.kind === 'dive_center' ||
        (o.kind === 'shop' &&
          (o.shopType === 'offline' || o.shopType === undefined))),
  )
  @Type(() => Number)
  @IsNumber()
  @Min(-90)
  @Max(90)
  latitude?: number;

  @ValidateIf(
    (o: SubmitPartnerRegistrationDto) =>
      !o.claimDiveCenterId &&
      !o.claimShopId &&
      (o.kind === 'dive_center' ||
        (o.kind === 'shop' &&
          (o.shopType === 'offline' || o.shopType === undefined))),
  )
  @Type(() => Number)
  @IsNumber()
  @Min(-180)
  @Max(180)
  longitude?: number;

  @IsBoolean()
  @Equals(true, { message: 'Personal data processing consent is required' })
  personalDataConsent: boolean;

  @IsString()
  @MinLength(20)
  @MaxLength(2000)
  personalDataConsentText: string;

  /** Claim an existing catalog listing instead of creating a new entity. */
  @IsOptional()
  @IsString()
  @MaxLength(64)
  claimDiveCenterId?: string;

  @IsOptional()
  @IsString()
  @MaxLength(64)
  claimShopId?: string;

  /**
   * Uploaded ownership proof path.
   * Preferred: `/api/v1/partner-registrations/proofs/<uuid>.ext` (private).
   * Legacy: `/api/media/files/<uuid>.ext` (older clients) — migrated to private on submit.
   */
  @IsOptional()
  @IsString()
  @MaxLength(500)
  proofDocumentUrl?: string;

  /**
   * Short-lived token from POST /v1/partner-registrations/session (email required).
   * Session email OTP must be verified and match contactEmail on every submit.
   * Claims additionally require proofDocumentUrl bound to this session.
   */
  @IsString()
  @MinLength(20)
  @MaxLength(500)
  registrationSessionToken: string;
}
