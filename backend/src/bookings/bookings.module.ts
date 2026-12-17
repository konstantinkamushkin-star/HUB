import { Module } from '@nestjs/common';
import { BookingsController } from './bookings.controller';
import { BookingsService } from './bookings.service';
import { BookingsStripeService } from './bookings-stripe.service';
import { BookingRemindersService } from './booking-reminders.service';
import { BookingGearHoldsService } from './booking-gear-holds.service';
import { BookingsAdminController } from './bookings-admin.controller';
import { BookingsInstructorController } from './bookings-instructor.controller';
import { NotificationsModule } from '../notifications/notifications.module';
import { PushModule } from '../push/push.module';

@Module({
  imports: [NotificationsModule, PushModule],
  controllers: [
    BookingsController,
    BookingsAdminController,
    BookingsInstructorController,
  ],
  providers: [
    BookingsService,
    BookingsStripeService,
    BookingRemindersService,
    BookingGearHoldsService,
  ],
  exports: [BookingsService, BookingsStripeService],
})
export class BookingsModule {}
