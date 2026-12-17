import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import {
  Equals,
  IsBoolean,
  IsIn,
  IsOptional,
  IsString,
  MaxLength,
  MinLength,
  ValidateIf,
} from 'class-validator';

export class OAuthLinkSendCodeDto {
  @ApiProperty({ description: 'Apple or Google identity/ID token' })
  @IsString()
  @MinLength(10)
  idToken: string;

  @ApiProperty({ enum: ['apple', 'google'] })
  @IsString()
  @IsIn(['apple', 'google'])
  provider: 'apple' | 'google';

  @ApiProperty({
    example: true,
    description: 'User consent to personal data processing (required)',
  })
  @IsBoolean()
  @Equals(true, { message: 'Personal data processing consent is required' })
  personalDataConsent: boolean;

  @ApiProperty({
    description: 'Consent text shown in the app',
    minLength: 20,
    maxLength: 2000,
  })
  @IsString()
  @MinLength(20)
  @MaxLength(2000)
  personalDataConsentText: string;
}

export class OAuthLinkConfirmDto {
  @ApiProperty({ description: 'Apple or Google identity/ID token' })
  @IsString()
  @MinLength(10)
  idToken: string;

  @ApiProperty({ enum: ['apple', 'google'] })
  @IsString()
  @IsIn(['apple', 'google'])
  provider: 'apple' | 'google';

  @ApiPropertyOptional({
    description: 'Existing account password (one of password or emailCode required)',
  })
  @ValidateIf((o: OAuthLinkConfirmDto) => !o.emailCode?.trim())
  @IsString()
  @MinLength(1)
  @MaxLength(200)
  password?: string;

  @ApiPropertyOptional({
    description: 'Email OTP sent via POST /auth/oauth/link/send-code',
  })
  @ValidateIf((o: OAuthLinkConfirmDto) => !o.password?.trim())
  @IsString()
  @MinLength(4)
  @MaxLength(32)
  emailCode?: string;

  @ApiProperty({
    example: true,
    description: 'User consent to personal data processing (required)',
  })
  @IsBoolean()
  @Equals(true, { message: 'Personal data processing consent is required' })
  personalDataConsent: boolean;

  @ApiProperty({
    description: 'Consent text shown in the app',
    minLength: 20,
    maxLength: 2000,
  })
  @IsString()
  @MinLength(20)
  @MaxLength(2000)
  personalDataConsentText: string;
}
