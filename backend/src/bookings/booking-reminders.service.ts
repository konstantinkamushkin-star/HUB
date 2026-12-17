import { Injectable, Logger } from '@nestjs/common';
import { Cron } from '@nestjs/schedule';
import { BookingsService } from './bookings.service';

/**
 * Periodic booking_reminder sender (24h-before + day-of).
 * Honors bookingReminders via PushService type=booking_reminder.
 */
@Injectable()
export class BookingRemindersService {
  private readonly logger = new Logger(BookingRemindersService.name);
  private running = false;

  constructor(private readonly bookingsService: BookingsService) {}

  /** Every 15 minutes (6-field cron; Nest schedule uses seconds). */
  @Cron('0 */15 * * * *')
  async tick(): Promise<void> {
    if (this.running) {
      return;
    }
    this.running = true;
    try {
      await this.bookingsService.processBookingReminders();
    } catch (e) {
      this.logger.warn(
        `booking reminder cron failed: ${e instanceof Error ? e.message : String(e)}`,
      );
    } finally {
      this.running = false;
    }
  }
}
