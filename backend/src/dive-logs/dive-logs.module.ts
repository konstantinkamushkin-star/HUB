import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { DiveLogEntity } from './entities/dive-log.entity';
import { DiveSiteEntity } from '../dive-sites/entities/dive-site.entity';
import { FeedPost } from '../feed/entities/feed-post.entity';
import { MediaModule } from '../media/media.module';
import { DiveLogsController } from './dive-logs.controller';
import { DiveLogsService } from './dive-logs.service';

@Module({
  imports: [
    TypeOrmModule.forFeature([DiveLogEntity, DiveSiteEntity, FeedPost]),
    MediaModule,
  ],
  controllers: [DiveLogsController],
  providers: [DiveLogsService],
})
export class DiveLogsModule {}
