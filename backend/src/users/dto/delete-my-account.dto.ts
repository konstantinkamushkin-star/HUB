import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { IsOptional, IsString, MaxLength, MinLength } from 'class-validator';

export class DeleteMyAccountDto {
  @ApiProperty({
    example: 'DELETE',
    description: 'Explicit destructive action confirmation',
  })
  @IsString()
  @MinLength(6)
  @MaxLength(32)
  confirmation: string;

  @ApiPropertyOptional({
    example: 'CurrentPassword123!',
    description:
      'Password re-auth. Provide this or emailCode (from POST /users/me/delete/send-code).',
  })
  @IsOptional()
  @IsString()
  @MinLength(1)
  @MaxLength(256)
  currentPassword?: string;

  @ApiPropertyOptional({
    description:
      'Email OTP for account deletion when password re-auth is unavailable (OAuth-only).',
  })
  @IsOptional()
  @IsString()
  @MinLength(4)
  @MaxLength(32)
  emailCode?: string;
}
