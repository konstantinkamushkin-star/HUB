import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { AuthModule } from '../auth/auth.module';
import { BookingsModule } from '../bookings/bookings.module';
import { ChatModule } from '../chat/chat.module';
import { MailModule } from '../mail/mail.module';
import { TripsController } from './trips.controller';
import { TripsService } from './trips.service';
import { TripsWriteService } from './trips-write.service';
import { TripImportModule } from '../trip-import/trip-import.module';
import { BuddySearchModule } from '../buddy-search/buddy-search.module';

@Module({
  imports: [
    TypeOrmModule.forFeature([]),
    TripImportModule,
    AuthModule,
    BookingsModule,
    ChatModule,
    MailModule,
    BuddySearchModule,
  ],
  controllers: [TripsController],
  providers: [TripsService, TripsWriteService],
  exports: [TripsService, TripsWriteService],
})
export class TripsModule {}
