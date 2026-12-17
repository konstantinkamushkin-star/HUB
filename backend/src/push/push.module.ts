import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { UserPushDevice } from './entities/user-push-device.entity';
import { User } from '../users/entities/user.entity';
import { NotificationsModule } from '../notifications/notifications.module';
import { PushService } from './push.service';

@Module({
  imports: [
    TypeOrmModule.forFeature([UserPushDevice, User]),
    NotificationsModule,
  ],
  providers: [PushService],
  exports: [PushService],
})
export class PushModule {}
