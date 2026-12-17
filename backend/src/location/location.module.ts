import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { User } from '../users/entities/user.entity';
import { UserLocationEntity } from './entities/user-location.entity';
import { LocationService } from './location.service';
import { LocationFriendsController } from './location-friends.controller';
import { FriendsModule } from '../friends/friends.module';
import { AuthModule } from '../auth/auth.module';
import { RuAccountsModule } from '../ru-accounts/ru-accounts.module';
import { MediaModule } from '../media/media.module';

@Module({
  imports: [
    TypeOrmModule.forFeature([UserLocationEntity, User]),
    FriendsModule,
    AuthModule,
    MediaModule,
    RuAccountsModule,
  ],
  controllers: [LocationFriendsController],
  providers: [LocationService],
  exports: [LocationService],
})
export class LocationModule {}
