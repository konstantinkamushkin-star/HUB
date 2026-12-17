import { IsOptional, IsString, MaxLength, MinLength } from 'class-validator';

export class AdminTotpDisableDto {
  @IsString()
  @MinLength(1)
  password: string;

  /**
   * Required when TOTP is already enabled — password alone must not drop 2FA
   * (stolen session + password would otherwise disable step-up).
   */
  @IsOptional()
  @IsString()
  @MinLength(6)
  @MaxLength(10)
  code?: string;
}
