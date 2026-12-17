import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { AuthModule } from '../auth/auth.module';
import { FriendsModule } from '../friends/friends.module';
import { BuddySearchModule } from '../buddy-search/buddy-search.module';
import { NotificationsModule } from '../notifications/notifications.module';
import { PushModule } from '../push/push.module';
import { MediaModule } from '../media/media.module';
import { User } from '../users/entities/user.entity';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { ChatConversation } from './entities/chat-conversation.entity';
import { ChatParticipant } from './entities/chat-participant.entity';
import { ChatMessageEntity } from './entities/chat-message.entity';
import { ChatService } from './chat.service';
import { ChatController } from './chat.controller';
import { ChatGateway } from './chat.gateway';
import { ChatRedisFanoutService } from './chat-redis-fanout.service';

@Module({
  imports: [
    TypeOrmModule.forFeature([
      ChatConversation,
      ChatParticipant,
      ChatMessageEntity,
      User,
      DiveCenterEntity,
      ShopEntity,
    ]),
    AuthModule,
    FriendsModule,
    BuddySearchModule,
    NotificationsModule,
    PushModule,
    MediaModule,
  ],
  controllers: [ChatController],
  providers: [ChatService, ChatGateway, ChatRedisFanoutService],
  exports: [ChatService],
})
export class ChatModule {}
