import { Module, forwardRef } from '@nestjs/common';
import { APP_INTERCEPTOR } from '@nestjs/core';
import { TypeOrmModule } from '@nestjs/typeorm';
import { AuthModule } from '../auth/auth.module';
import { AdminVerificationRequestEntity } from '../admin/entities/admin-verification-request.entity';
import { ChatParticipant } from '../chat/entities/chat-participant.entity';
import { MediaController } from './media.controller';
import { MediaService } from './media.service';
import { SignPrivateMediaUrlsInterceptor } from './sign-private-media-urls.interceptor';

@Module({
  imports: [
    forwardRef(() => AuthModule),
    TypeOrmModule.forFeature([
      AdminVerificationRequestEntity,
      ChatParticipant,
    ]),
  ],
  controllers: [MediaController],
  providers: [
    MediaService,
    {
      provide: APP_INTERCEPTOR,
      useClass: SignPrivateMediaUrlsInterceptor,
    },
  ],
  exports: [MediaService],
})
export class MediaModule {}
