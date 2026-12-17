import {
  IsObject,
  IsOptional,
  IsString,
  IsUUID,
  MaxLength,
} from 'class-validator';

export class IngestAnalyticsEventDto {
  @IsString()
  @MaxLength(128)
  name: string;

  /**
   * Optional bag of scalars. Server caps key count/size (see sanitizeAnalyticsProperties);
   * nested objects/arrays are dropped.
   */
  @IsOptional()
  @IsObject()
  properties?: Record<string, unknown>;

  /**
   * Ignored by the server. Kept optional for older clients; attribution uses
   * JWT `sub` when Authorization is present, otherwise null.
   */
  @IsOptional()
  @IsUUID()
  userId?: string;

  @IsOptional()
  @IsString()
  @MaxLength(128)
  sessionId?: string;

  @IsOptional()
  @IsString()
  @MaxLength(64)
  source?: string;
}
