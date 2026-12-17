import { Injectable, Logger } from '@nestjs/common';
import { Cron } from '@nestjs/schedule';
import { BookingsService } from './bookings.service';

/**
 * Expire abandoned unpaid gear soft-holds (and their pending bookings)
 * so rental SKUs / course / trip seats are not held forever after abandoned
 * PaymentSheets or abandoned on-site/cash creates.
 */
@Injectable()
export class BookingGearHoldsService {
  private readonly logger = new Logger(BookingGearHoldsService.name);
  private running = false;

  constructor(private readonly bookingsService: BookingsService) {}

  /** Every 10 minutes (6-field cron; Nest schedule uses seconds). */
  @Cron('0 */10 * * * *')
  async tick(): Promise<void> {
    if (this.running) {
      return;
    }
    this.running = true;
    try {
      const n = await this.bookingsService.expireAbandonedUnpaidSoftHolds();
      if (n > 0) {
        this.logger.log(`Expired ${n} abandoned unpaid soft-hold booking(s)`);
      }
    } catch (e) {
      this.logger.warn(
        `gear soft-hold sweeper failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    } finally {
      this.running = false;
    }
  }
}
