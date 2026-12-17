import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { AdminVerificationRequestEntity } from '../admin/entities/admin-verification-request.entity';
import { AdminModule } from '../admin/admin.module';
import { AuthModule } from '../auth/auth.module';
import { MediaModule } from '../media/media.module';
import { MailModule } from '../mail/mail.module';
import { PartnerRegistrationService } from './partner-registration.service';
import { PartnerRegistrationSessionService } from './partner-registration-session.service';
import { PartnerRegistrationController } from './partner-registration.controller';

@Module({
  imports: [
    TypeOrmModule.forFeature([
      DiveCenterEntity,
      ShopEntity,
      AdminVerificationRequestEntity,
    ]),
    AdminModule,
    AuthModule,
    MediaModule,
    MailModule,
  ],
  controllers: [PartnerRegistrationController],
  providers: [PartnerRegistrationService, PartnerRegistrationSessionService],
})
export class PartnerModule {}
