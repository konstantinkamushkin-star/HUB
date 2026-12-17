import { Module, forwardRef } from '@nestjs/common';
import { ConfigModule, ConfigService } from '@nestjs/config';
import { JwtModule } from '@nestjs/jwt';
import { TypeOrmModule } from '@nestjs/typeorm';
import { AnalyticsEventEntity } from '../admin/entities/analytics-event.entity';
import { AuthModule } from '../auth/auth.module';
import { resolveJwtSecret } from '../auth/jwt-secret.util';
import { AnalyticsIngestController } from './analytics-ingest.controller';
import { AnalyticsEventsService } from './analytics-events.service';

@Module({
  imports: [
    TypeOrmModule.forFeature([AnalyticsEventEntity]),
    // AccessTokenRevokeService — honor logout denylist on public ingest.
    forwardRef(() => AuthModule),
    JwtModule.registerAsync({
      imports: [ConfigModule],
      useFactory: (configService: ConfigService) => ({
        secret: resolveJwtSecret(configService),
      }),
      inject: [ConfigService],
    }),
  ],
  controllers: [AnalyticsIngestController],
  providers: [AnalyticsEventsService],
  exports: [AnalyticsEventsService],
})
export class AnalyticsModule {}
