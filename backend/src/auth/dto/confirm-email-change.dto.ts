import { ApiProperty } from '@nestjs/swagger';
import { IsString, MaxLength, MinLength } from 'class-validator';

export class ConfirmEmailChangeDto {
  @ApiProperty({ description: '6-digit code sent to the pending email address' })
  @IsString()
  @MinLength(4)
  @MaxLength(32)
  code: string;
}
