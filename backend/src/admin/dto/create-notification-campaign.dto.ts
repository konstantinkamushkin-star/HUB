import { IsIn, IsObject, IsOptional, IsString, MaxLength, MinLength } from 'class-validator';

export class CreateNotificationCampaignDto {
  @IsString()
  @IsIn(['push'])
  channel: string;

  @IsString()
  @MinLength(2)
  @MaxLength(255)
  title: string;

  @IsString()
  @MinLength(2)
  @MaxLength(5000)
  body: string;

  /**
   * Push: required — must include userIds and/or role and/or countryCode.
   * Broadcast-all (`all: true`) is rejected server-side. Optional `take`
   * caps recipients (default 500, max 2000).
   */
  @IsOptional()
  @IsObject()
  audience?: Record<string, unknown>;

  @IsString()
  @MinLength(3)
  @MaxLength(500)
  reason: string;
}
