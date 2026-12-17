import {
  Body,
  Controller,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Post,
  Request,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { BookingsService } from './bookings.service';
import { CompleteInstructorBookingDto } from './dto/complete-instructor-booking.dto';

@ApiTags('instructor-bookings')
@Controller('instructor/bookings')
export class BookingsInstructorController {
  constructor(private readonly bookingsService: BookingsService) {}

  @Get()
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Get bookings for instructor schedule' })
  async getInstructorBookings(
    @Request() req: { user: { sub: string; role?: string } },
  ) {
    return this.bookingsService.getInstructorBookings(
      req.user.sub,
      req.user.role,
    );
  }

  @Post(':bookingId/complete')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary: 'Mark booking as completed by instructor',
    description:
      'Optional finalPriceAmount / manualVerificationNote override (same honesty rules as admin status PATCH). Price override requires center owner / trip organizer / MANAGE_BILLING.',
  })
  async completeBooking(
    @Request() req: { user: { sub: string; role?: string } },
    @Param('bookingId') bookingId: string,
    @Body() dto?: CompleteInstructorBookingDto,
  ) {
    return this.bookingsService.markCompletedByInstructor(
      bookingId,
      req.user.sub,
      req.user.role,
      {
        finalPriceAmount: dto?.finalPriceAmount,
        finalPriceCurrency: dto?.finalPriceCurrency,
        manualVerificationNote: dto?.manualVerificationNote,
      },
    );
  }
}
