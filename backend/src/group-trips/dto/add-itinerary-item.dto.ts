import {
  IsDateString,
  IsOptional,
  IsString,
  IsUUID,
  MaxLength,
  MinLength,
  ValidateIf,
} from 'class-validator';

export class AddGroupTripItineraryDto {
  @IsOptional()
  @IsUUID()
  id?: string;

  @IsDateString()
  date: string;

  @IsString()
  @MinLength(1)
  @MaxLength(16)
  time: string;

  @IsString()
  @MinLength(1)
  @MaxLength(500)
  activity: string;

  @IsOptional()
  @ValidateIf((_, v) => v != null && v !== '')
  @IsUUID()
  diveSiteId?: string | null;

  @IsOptional()
  @ValidateIf((_, v) => v != null && v !== '')
  @IsUUID()
  diveCenterId?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(1000)
  notes?: string | null;
}
