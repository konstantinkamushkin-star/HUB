import { Module } from '@nestjs/common';
import { ImageProcessingController } from './image-processing.controller';
import { ImageProcessingService } from './image-processing.service';
import { UnderwaterAiModule } from '../underwater-ai/underwater-ai.module';
import { MediaModule } from '../media/media.module';

@Module({
  imports: [UnderwaterAiModule, MediaModule],
  controllers: [ImageProcessingController],
  providers: [ImageProcessingService],
})
export class ImageProcessingModule {}
