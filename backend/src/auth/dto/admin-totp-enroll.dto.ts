import { IsString, Length, MinLength } from 'class-validator';

export class AdminTotpEnrollSetupDto {
  @IsString()
  @MinLength(20)
  enrollToken: string;
}

export class AdminTotpEnrollConfirmDto {
  @IsString()
  @MinLength(20)
  enrollToken: string;

  @IsString()
  @Length(6, 8)
  code: string;
}
