import { Type } from 'class-transformer';
import {
  IsArray,
  IsDateString,
  IsIn,
  IsInt,
  IsObject,
  IsOptional,
  IsString,
  IsUUID,
  Matches,
  Max,
  MaxLength,
  Min,
  ValidateNested,
} from 'class-validator';
import { PaymentDto } from './payment.dto';

export class CreateBookingDto {
  /** Client-generated id (iOS/Android); ignored by insert (DB generates). */
  @IsOptional()
  @IsUUID()
  id?: string;

  /**
   * Client idempotency key (dive-log parity). Same user + clientRequestId
   * returns the existing booking instead of inserting a duplicate (Stripe
   * confirm + create retries, on-site double-tap).
   */
  @IsOptional()
  @IsUUID()
  clientRequestId?: string;

  /** Echo of auth user; server uses JWT `sub` instead. */
  @IsOptional()
  @IsUUID()
  userId?: string;

  /**
   * Required for center catalog bookings. Optional for `trip:{uuid}` holds
   * (instructor/user-organized trips) — then set instructorId to the organizer.
   */
  @IsOptional()
  @IsUUID()
  diveCenterId?: string;

  @IsString()
  @MaxLength(120)
  serviceId: string;

  @IsOptional()
  @IsUUID()
  diveSiteId?: string;

  @IsOptional()
  @IsUUID()
  instructorId?: string;

  @IsDateString()
  date: string;

  @IsOptional()
  @IsDateString()
  dateEnd?: string;

  @IsString()
  @Matches(/^\d{2}:\d{2}$/)
  startTime: string;

  @IsArray()
  participants: unknown[];

  @IsOptional()
  @IsArray()
  gearRental?: unknown[];

  @ValidateNested()
  @Type(() => PaymentDto)
  payment: PaymentDto;

  @IsOptional()
  @IsIn(['pending', 'quoted', 'confirmed', 'completed', 'cancelled', 'refunded'])
  status?:
    | 'pending'
    | 'quoted'
    | 'confirmed'
    | 'completed'
    | 'cancelled'
    | 'refunded';

  @IsOptional()
  @IsString()
  @MaxLength(6000)
  notes?: string;

  @IsOptional()
  @IsIn(['open_water', 'pool'])
  bookingType?: 'open_water' | 'pool';

  @IsOptional()
  @IsIn(['instant', 'manual_approval'])
  requestMode?: 'instant' | 'manual_approval';

  @IsOptional()
  @IsString()
  @MaxLength(120)
  sessionId?: string;

  @IsOptional()
  @IsInt()
  @Min(1)
  @Max(200)
  participantsCount?: number;

  @IsOptional()
  @IsObject()
  instructorPreferences?: Record<string, unknown>;

  @IsOptional()
  @IsObject()
  equipmentRental?: Record<string, unknown>;

  /**
   * Selected roomPrices / yachtPrices row id for trip:{uuid} bookings.
   * Stamped onto roster seats so cabinCount/roomCount inventory can be enforced.
   */
  @IsOptional()
  @IsString()
  @MaxLength(80)
  priceOptionId?: string;

  @IsOptional()
  @IsDateString()
  createdAt?: string;

  @IsOptional()
  @IsDateString()
  updatedAt?: string;
}
