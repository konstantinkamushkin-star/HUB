import { ApiProperty } from '@nestjs/swagger';
import { IsIn, IsString, MaxLength, MinLength } from 'class-validator';

export class OAuthUnlinkDto {
  @ApiProperty({ enum: ['apple', 'google'] })
  @IsString()
  @IsIn(['apple', 'google'])
  provider: 'apple' | 'google';

  @ApiProperty({
    description:
      'Current account password. Required when the account has a password hash (step-up). OAuth-only accounts may omit when another login method remains.',
  })
  @IsString()
  @MinLength(1)
  @MaxLength(200)
  password: string;
}
