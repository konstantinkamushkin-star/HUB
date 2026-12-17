import { IsBoolean, IsIn, IsOptional, IsString, MinLength } from 'class-validator';

export class RegisterPushTokenDto {
  /** FCM/APNs tokens are long; short strings enable trivial reclaim DoS. */
  @IsString()
  @MinLength(32)
  token: string;

  @IsOptional()
  @IsIn(['ios', 'android'])
  platform?: string;

  /**
   * Required to reclaim a token recently bound to another user (or platform
   * mismatch). Fail-closed without this — posting the token string alone is
   * not proof of possession for cross-user steal.
   */
  @IsOptional()
  @IsBoolean()
  confirmReplace?: boolean;
}
