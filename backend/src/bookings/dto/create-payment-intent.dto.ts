import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  IsArray,
  IsBoolean,
  IsDateString,
  IsInt,
  IsNumber,
  IsOptional,
  IsString,
  IsUUID,
  Max,
  MaxLength,
  Min,
} from 'class-validator';

/**
 * Client sends booking context; server prices from DB.
 * Optional `amount` is only used to reject mismatches — never to charge.
 */
export class CreatePaymentIntentDto {
  @IsUUID()
  diveCenterId: string;

  /** Optional client estimate for mismatch detection only. */
  @IsOptional()
  @IsNumber()
  @Min(0)
  amount?: number;

  /** Optional; ignored — currency comes from catalog/trip. */
  @IsOptional()
  @IsString()
  @MaxLength(8)
  currency?: string;

  @IsOptional()
  @IsString()
  @MaxLength(120)
  serviceId?: string;

  @IsOptional()
  @IsUUID()
  courseId?: string;

  @IsOptional()
  @IsUUID()
  tripId?: string;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(200)
  participantsCount?: number;

  @IsOptional()
  @Type(() => Number)
  @IsInt()
  @Min(1)
  @Max(365)
  days?: number;

  /**
   * Preferred booking start (ISO date/datetime). Bound into PI metadata for
   * orphan reclaim so provisional "today" is not used when the client knew the date.
   */
  @IsOptional()
  @IsDateString()
  bookingDate?: string;

  /** Preferred booking end (ISO date/datetime); optional multi-day span. */
  @IsOptional()
  @IsDateString()
  bookingDateEnd?: string;

  @IsOptional()
  @IsBoolean()
  needsEquipmentRental?: boolean;

  @IsOptional()
  @IsBoolean()
  needsPrivateInstructor?: boolean;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(200)
  @IsBoolean({ each: true })
  participantIsDiving?: boolean[];

  /**
   * Concrete center_gear_items ids to price into the PaymentIntent.
   * Required (non-empty, all catalog-priced) when needsEquipmentRental is true.
   */
  @IsOptional()
  @IsArray()
  @ArrayMaxSize(50)
  @IsUUID('4', { each: true })
  gearItemIds?: string[];

  /**
   * Selected roomPrices / yachtPrices row id when the trip has a cabin/room catalog.
   * Required by server quote when structured prices are positive.
   */
  @IsOptional()
  @IsString()
  @MaxLength(120)
  priceOptionId?: string;
}
