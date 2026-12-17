import { Type } from 'class-transformer';
import {
  ArrayMaxSize,
  ArrayMinSize,
  IsArray,
  IsBoolean,
  IsInt,
  IsNumber,
  IsOptional,
  IsString,
  IsUUID,
  Matches,
  Max,
  MaxLength,
  Min,
  MinLength,
  ValidateNested,
} from 'class-validator';
import { PaymentDto } from '../../bookings/dto/payment.dto';

export class BookTripParticipantDto {
  @IsOptional()
  @IsString()
  @MaxLength(80)
  id?: string;

  @IsOptional()
  @IsUUID()
  userId?: string;

  @IsString()
  @MinLength(1)
  @MaxLength(200)
  name: string;

  @IsOptional()
  @IsString()
  @MaxLength(320)
  email?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(40)
  phoneNumber?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(120)
  certificationLevel?: string | null;

  @IsOptional()
  @IsString()
  @MaxLength(8)
  instructorLanguage?: string | null;

  @IsOptional()
  @IsInt()
  @Min(0)
  @Max(100000)
  numberOfDives?: number | null;

  @IsOptional()
  @IsBoolean()
  canSwim?: boolean | null;

  @IsOptional()
  @IsNumber()
  @Min(30)
  @Max(300)
  heightCm?: number | null;

  @IsOptional()
  @IsNumber()
  @Min(10)
  @Max(400)
  weightKg?: number | null;

  @IsOptional()
  @IsString()
  @Matches(/^\d{4}-\d{2}-\d{2}$/)
  lastDiveDate?: string | null;

  @IsOptional()
  @IsBoolean()
  isDiving?: boolean;

  @IsOptional()
  @IsString()
  bookedAt?: string;
}

export class RequestedCourseDto {
  @IsString()
  @MaxLength(80)
  id: string;

  @IsOptional()
  @IsString()
  @MaxLength(200)
  name?: string;
}

export class BookTripDto {
  @IsArray()
  @ArrayMinSize(1)
  @ArrayMaxSize(50)
  @ValidateNested({ each: true })
  @Type(() => BookTripParticipantDto)
  participants: BookTripParticipantDto[];

  /**
   * Required for priced trips (service rejects omit). Free trips must use join.
   * Card methods require `transactionId` = Stripe `pi_…` after PaymentSheet.
   * On-site (center or instructor trip) creates a booking hold (soft-hold TTL);
   * unpaid card stays pending until webhook markPaid.
   */
  @IsOptional()
  @ValidateNested()
  @Type(() => PaymentDto)
  payment?: PaymentDto;

  @IsOptional()
  @IsString()
  @MaxLength(6000)
  notes?: string;

  @IsOptional()
  @IsArray()
  @ArrayMaxSize(20)
  @ValidateNested({ each: true })
  @Type(() => RequestedCourseDto)
  requestedCourses?: RequestedCourseDto[];

  /**
   * Client idempotency key forwarded to booking create (Stripe confirm retries).
   */
  @IsOptional()
  @IsUUID()
  clientRequestId?: string;

  /**
   * Selected roomPrices / yachtPrices row id when the trip has a cabin/room catalog.
   * Required when structured prices are positive (honest quote / refuse undercharge).
   */
  @IsOptional()
  @IsString()
  @MaxLength(120)
  priceOptionId?: string;

  /**
   * Optional concrete rental SKUs (center_gear_items). When present, client
   * payment.amount must include priced gear (same total createBooking asserts).
   */
  @IsOptional()
  @IsArray()
  gearRental?: unknown[];
}
