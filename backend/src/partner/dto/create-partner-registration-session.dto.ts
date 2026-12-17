import { IsEmail, IsString, MaxLength } from 'class-validator';

export class CreatePartnerRegistrationSessionDto {
  /**
   * Required — OTP is emailed; verify via
   * POST /v1/partner-registrations/session/verify-otp before submit/proof.
   */
  @IsEmail()
  @MaxLength(255)
  email: string;
}

export class VerifyPartnerRegistrationSessionOtpDto {
  @IsString()
  @MaxLength(500)
  sessionToken: string;

  @IsString()
  @MaxLength(32)
  code: string;
}
