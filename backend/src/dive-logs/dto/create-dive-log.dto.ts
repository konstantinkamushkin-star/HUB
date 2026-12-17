import {
  IsArray,
  IsBoolean,
  IsDateString,
  IsInt,
  IsNumber,
  IsOptional,
  IsString,
  IsUUID,
  Min,
} from 'class-validator';

export class CreateDiveLogDto {
  @IsOptional()
  @IsUUID()
  diveSiteId?: string;

  @IsOptional()
  @IsUUID()
  diveCenterId?: string;

  @IsOptional()
  @IsString()
  buddy?: string;

  @IsOptional()
  @IsString()
  country?: string;

  @IsOptional()
  @IsString()
  title?: string;

  @IsOptional()
  @IsString()
  locationName?: string;

  /** Optional map-picked coordinates (Android/iOS add-dive map picker). */
  @IsOptional()
  @IsNumber()
  latitude?: number;

  @IsOptional()
  @IsNumber()
  longitude?: number;

  @IsDateString()
  date: string;

  @IsOptional()
  @IsDateString()
  startTime?: string;

  @IsOptional()
  @IsDateString()
  endTime?: string;

  @IsInt()
  @Min(1, { message: 'bottomTimeMin' })
  duration: number;

  @IsNumber()
  @Min(0.01, { message: 'maxDepthMin' })
  maxDepth: number;

  @IsOptional()
  @IsNumber()
  averageDepth?: number;

  @IsOptional()
  @IsNumber()
  waterTemperature?: number;

  @IsOptional()
  @IsNumber()
  visibility?: number;

  @IsOptional()
  @IsString()
  current?: string;

  @IsOptional()
  @IsString()
  diveType?: string;

  @IsOptional()
  @IsString()
  notes?: string;

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  photoUrls?: string[];

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  videoUrls?: string[];

  @IsOptional()
  @IsArray()
  @IsString({ each: true })
  fishSpecies?: string[];

  @IsOptional()
  @IsBoolean()
  isPublished?: boolean;

  /**
   * Client-generated UUID for idempotent create. Retries with the same key
   * return the existing dive log instead of inserting a duplicate.
   */
  @IsOptional()
  @IsUUID()
  clientRequestId?: string;
}
