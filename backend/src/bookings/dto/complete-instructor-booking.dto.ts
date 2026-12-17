import { IsNumber, IsOptional, IsString, MaxLength, Min } from 'class-validator';

/**
 * Optional body for `POST /instructor/bookings/:id/complete`.
 * Same override fields as admin `UpdateBookingStatusDto` so underquoted
 * on-site holds can be completed without ops when the actor may settle.
 */
export class CompleteInstructorBookingDto {
  @IsOptional()
  @IsNumber()
  @Min(0)
  finalPriceAmount?: number;

  @IsOptional()
  @IsString()
  @MaxLength(8)
  finalPriceCurrency?: string;

  @IsOptional()
  @IsString()
  @MaxLength(2000)
  manualVerificationNote?: string;
}
