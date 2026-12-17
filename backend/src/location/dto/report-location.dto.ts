import { ApiProperty, ApiPropertyOptional } from '@nestjs/swagger';
import { IsBoolean, IsIn, IsNumber, IsOptional, Max, Min } from 'class-validator';

export class ReportLocationDto {
  @ApiProperty()
  @IsNumber()
  @Min(-90)
  @Max(90)
  latitude: number;

  @ApiProperty()
  @IsNumber()
  @Min(-180)
  @Max(180)
  longitude: number;

  @ApiPropertyOptional()
  @IsOptional()
  @IsNumber()
  @Min(0)
  accuracyMeters?: number;

  @ApiPropertyOptional({ enum: ['live', 'last_known'] })
  @IsOptional()
  @IsIn(['live', 'last_known'])
  source?: 'live' | 'last_known';

  /**
   * Ignored for enabling: share_location must be set via PATCH /users/me/settings/privacy.
   * Kept for client compatibility; server never auto-enables from this flag.
   */
  @ApiPropertyOptional()
  @IsOptional()
  @IsBoolean()
  shareLocation?: boolean;
}
