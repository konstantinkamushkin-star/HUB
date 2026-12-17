import { ApiProperty } from '@nestjs/swagger';
import { IsEmail, IsString, MinLength, IsOptional, Matches, IsBoolean, Equals, MaxLength, IsISO31661Alpha2 } from 'class-validator';

export class RegisterDto {
  @ApiProperty({ example: 'john.doe@example.com' })
  @IsEmail()
  email: string;

  @ApiProperty({ example: 'SecurePassword123!', minLength: 8 })
  @IsString()
  @MinLength(8)
  password: string;

  @ApiProperty({
    example: 'john_diver',
    required: false,
    description: 'Public @handle: 3–30 lowercase letters, numbers, or underscores',
  })
  @IsOptional()
  @IsString()
  @MaxLength(31)
  username?: string;

  @ApiProperty({ example: 'John', required: false })
  @IsOptional()
  @IsString()
  @MaxLength(80)
  firstName?: string;

  @ApiProperty({ example: 'Doe', required: false })
  @IsOptional()
  @IsString()
  @MaxLength(80)
  lastName?: string;

  @ApiProperty({
    example: 'RU',
    description: 'ISO 3166-1 alpha-2. Required: decides where personal data is stored.',
  })
  @IsISO31661Alpha2()
  countryCode: string;

  @ApiProperty({ example: '+1234567890', required: false })
  @IsOptional()
  @IsString()
  @Matches(/^\+?[1-9]\d{1,14}$/, { message: 'Invalid phone number format' })
  phone?: string;

  @ApiProperty({
    example: true,
    description: 'User consent to personal data processing',
  })
  @IsBoolean()
  @Equals(true, { message: 'Personal data processing consent is required' })
  personalDataConsent: boolean;

  @ApiProperty({
    example:
      'I consent to the processing of my personal data for account creation, authentication, communication, and service delivery in DiveHub.',
    description: 'Consent text shown to user at registration',
  })
  @IsString()
  @MinLength(20)
  @MaxLength(2000)
  personalDataConsentText: string;
}
