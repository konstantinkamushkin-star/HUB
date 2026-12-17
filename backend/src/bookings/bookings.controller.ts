import {
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Post,
  Query,
  Request,
  Res,
  UseGuards,
  Body,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import type { Response } from 'express';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import {
  BOOKING_CREATE_CREATED,
  BookingsService,
} from './bookings.service';
import { BookingsStripeService } from './bookings-stripe.service';
import { CreateBookingDto } from './dto/create-booking.dto';
import { CreatePaymentIntentDto } from './dto/create-payment-intent.dto';
import { CancelPaymentIntentDto } from './dto/cancel-payment-intent.dto';
import { ReclaimPaymentIntentDto } from './dto/reclaim-payment-intent.dto';

@ApiTags('bookings')
@Controller('bookings')
export class BookingsController {
  constructor(
    private readonly bookingsService: BookingsService,
    private readonly bookingsStripe: BookingsStripeService,
  ) {}

  @Post()
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @ApiOperation({
    summary: 'Create booking request',
    description:
      'Returns 201 on first insert; 200 when an idempotent clientRequestId / PaymentIntent replay returns an existing booking.',
  })
  async createBooking(
    @Request() req: { user: { sub: string } },
    @Body() dto: CreateBookingDto,
    @Res({ passthrough: true }) res: Response,
  ) {
    const body = await this.bookingsService.createBooking(req.user.sub, dto);
    const created = (body as { [BOOKING_CREATE_CREATED]?: boolean })[
      BOOKING_CREATE_CREATED
    ];
    res.status(created === false ? HttpStatus.OK : HttpStatus.CREATED);
    return body;
  }

  @Post('payment-intent')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Create Stripe PaymentIntent for an online booking deposit (requires STRIPE_SECRET_KEY)',
  })
  async createPaymentIntent(
    @Request() req: { user: { sub: string } },
    @Body() dto: CreatePaymentIntentDto,
  ) {
    // Amount/currency from DB only — client `amount` is mismatch-check only.
    // userId from JWT is bound into PI metadata (prevents cross-user PI reuse).
    return this.bookingsStripe.createPaymentIntent({
      userId: req.user.sub,
      diveCenterId: dto.diveCenterId,
      clientAmount: dto.amount,
      serviceId: dto.serviceId,
      courseId: dto.courseId,
      tripId: dto.tripId,
      participantsCount: dto.participantsCount,
      days: dto.days,
      bookingDate: dto.bookingDate,
      bookingDateEnd: dto.bookingDateEnd,
      needsEquipmentRental: dto.needsEquipmentRental,
      needsPrivateInstructor: dto.needsPrivateInstructor,
      participantIsDiving: dto.participantIsDiving,
      gearItemIds: dto.gearItemIds,
      priceOptionId: dto.priceOptionId,
    });
  }

  @Post('reclaim-payment-intent')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Create a pending booking from a succeeded PaymentIntent when booking create never ran (same user as PI metadata)',
  })
  async reclaimPaymentIntent(
    @Request() req: { user: { sub: string } },
    @Body() dto: ReclaimPaymentIntentDto,
  ) {
    const result = await this.bookingsService.reclaimOrphanPaymentIntent(
      dto.paymentIntentId,
      { actorUserId: req.user.sub },
    );
    return { ...result.booking, reclaimed: result.created };
  }

  @Post('cancel-payment-intent')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Best-effort cancel of an unpaid PaymentIntent owned by the caller (PaymentSheet dismiss)',
  })
  async cancelPaymentIntent(
    @Request() req: { user: { sub: string } },
    @Body() dto: CancelPaymentIntentDto,
  ) {
    return this.bookingsStripe.cancelUnpaidPaymentIntentForUser(
      req.user.sub,
      dto.paymentIntentId,
    );
  }

  @Get()
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Get user bookings (or admin query by userId)' })
  async getBookings(
    @Request() req: { user: { sub: string; role?: string } },
    @Query('userId') userId?: string,
  ) {
    return this.bookingsService.getBookingsForUser(
      req.user.sub,
      req.user.role,
      userId,
    );
  }
}
