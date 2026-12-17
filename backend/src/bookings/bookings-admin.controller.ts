import {
  Body,
  Controller,
  ForbiddenException,
  Get,
  HttpCode,
  HttpStatus,
  Param,
  Patch,
  Post,
  Query,
  Request,
  UseGuards,
} from '@nestjs/common';
import { ApiBearerAuth, ApiOperation, ApiTags } from '@nestjs/swagger';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import { BookingsService } from './bookings.service';
import { ReclaimPaymentIntentDto } from './dto/reclaim-payment-intent.dto';
import { UpdateBookingStatusDto } from './dto/update-booking-status.dto';

@ApiTags('admin-bookings')
@Controller('admin/bookings')
export class BookingsAdminController {
  constructor(private readonly bookingsService: BookingsService) {}

  @Get()
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Get bookings for admin or managed centers' })
  async getAdminBookings(
    @Request() req: {
      user: { sub: string; role?: string; adminTotpEnabled?: boolean };
    },
    @Query('centerId') centerId?: string,
  ) {
    this.assertStaffTotpIfAdmin(req.user);
    return this.bookingsService.getAdminBookings(
      req.user.sub,
      req.user.role,
      centerId,
    );
  }

  @Post('reclaim-payment-intent')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({
    summary:
      'Admin: create pending booking from a succeeded orphan PaymentIntent (billing admin)',
  })
  async reclaimPaymentIntent(
    @Request() req: {
      user: { sub: string; role?: string; adminTotpEnabled?: boolean };
    },
    @Body() dto: ReclaimPaymentIntentDto,
  ) {
    this.assertStaffTotpIfAdmin(req.user);
    const role = req.user.role;
    const perms = isAdminRole(role) ? ROLE_PERMISSIONS[role] ?? [] : [];
    // Money reclaim is MANAGE_BILLING only — SUPPORT (MANAGE_USERS) must not
    // mint bookings from orphan Stripe PIs or learn PI ids via this path.
    if (!perms.includes(Permission.MANAGE_BILLING)) {
      throw new ForbiddenException(
        'MANAGE_BILLING permission required to reclaim PaymentIntents',
      );
    }
    const result = await this.bookingsService.reclaimOrphanPaymentIntent(
      dto.paymentIntentId,
      { asAdmin: true },
    );
    return { ...result.booking, reclaimed: result.created };
  }

  @Patch(':bookingId/status')
  @UseGuards(JwtAuthGuard)
  @ApiBearerAuth()
  @HttpCode(HttpStatus.OK)
  @ApiOperation({ summary: 'Update booking status' })
  async updateStatus(
    @Request() req: {
      user: { sub: string; role?: string; adminTotpEnabled?: boolean };
    },
    @Param('bookingId') bookingId: string,
    @Body() dto: UpdateBookingStatusDto,
  ) {
    this.assertStaffTotpIfAdmin(req.user);
    return this.bookingsService.updateBookingStatus(
      bookingId,
      dto.status,
      req.user.sub,
      req.user.role,
      dto.finalPriceAmount,
      dto.finalPriceCurrency,
      dto.manualVerificationNote,
    );
  }

  /** Global staff must have enrolled TOTP; center owners may use this without admin role. */
  private assertStaffTotpIfAdmin(user: {
    role?: string;
    adminTotpEnabled?: boolean;
  }): void {
    if (!isAdminRole(user.role)) return;
    if (user.adminTotpEnabled !== true) {
      throw new ForbiddenException(
        'Admin two-factor authentication required',
      );
    }
  }
}
