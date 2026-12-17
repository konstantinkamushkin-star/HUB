import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { IsISO31661Alpha2, IsOptional, IsString, Matches, MaxLength, MinLength } from 'class-validator';

export class OAuthCompleteSignupDto {
  @ApiProperty({
    description: 'Short-lived token from POST /auth/apple|google with deferNewAccount=true',
  })
  @IsString()
  @MinLength(20)
  @MaxLength(4000)
  signupToken: string;

  @ApiProperty({ example: 'reef_diver', description: '3-30 lowercase letters, numbers, underscores' })
  @IsString()
  @MaxLength(31)
  username: string;

  @ApiProperty({
    example: 'RU',
    description: 'ISO 3166-1 alpha-2. Required: decides where personal data is stored.',
  })
  @IsISO31661Alpha2()
  countryCode: string;

  @ApiPropertyOptional({ maxLength: 80 })
  @IsOptional()
  @IsString()
  @MaxLength(80)
  firstName?: string;

  @ApiPropertyOptional({ maxLength: 80 })
  @IsOptional()
  @IsString()
  @MaxLength(80)
  lastName?: string;

  @ApiPropertyOptional({
    example: 'preset:turtle',
    description: 'Bundled avatar preset only; photos are uploaded after the session exists',
  })
  @IsOptional()
  @IsString()
  @Matches(/^preset:[a-z0-9_-]{1,40}$/)
  avatarUrl?: string;
}
