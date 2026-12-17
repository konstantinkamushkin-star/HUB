import {
  BadRequestException,
  Body,
  Controller,
  Get,
  Param,
  Post,
  Request,
  StreamableFile,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth } from '@nestjs/swagger';
import { createReadStream } from 'fs';
import { ImageProcessingService } from './image-processing.service';
import { ProcessImageDto } from './dto/process-image.dto';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';

@Controller('v1/image')
@UseGuards(JwtAuthGuard)
@ApiBearerAuth()
export class ImageProcessingController {
  constructor(private readonly imageProcessing: ImageProcessingService) {}

  @Post('upload')
  @UseInterceptors(
    FileInterceptor('image', {
      storage: createTempDiskStorage('divehub-image-processing'),
      limits: { fileSize: 35 * 1024 * 1024 },
    }),
  )
  async upload(
    @Request() req: { user: { sub: string } },
    @UploadedFile() file: Express.Multer.File | undefined,
  ) {
    if (!file || (!file.path && !file.buffer?.length)) {
      throw new BadRequestException('Image file is required (field: image)');
    }
    try {
      return await this.imageProcessing.saveUpload(
        req.user.sub,
        { buffer: file.buffer, path: file.path },
        file.originalname || 'upload.jpg',
      );
    } finally {
      await unlinkQuiet(file.path);
    }
  }

  @Post('process')
  async process(
    @Request() req: { user: { sub: string } },
    @Body() body: ProcessImageDto,
  ) {
    return this.imageProcessing.createJob(req.user.sub, body);
  }

  @Get('status/:jobId')
  async status(
    @Request() req: { user: { sub: string } },
    @Param('jobId') jobId: string,
  ) {
    return this.imageProcessing.getStatus(req.user.sub, jobId);
  }

  @Get('result/:jobId')
  async result(
    @Request() req: { user: { sub: string } },
    @Param('jobId') jobId: string,
  ): Promise<StreamableFile> {
    const fp = await this.imageProcessing.getResultPath(req.user.sub, jobId);
    const stream = createReadStream(fp);
    return new StreamableFile(stream, {
      type: 'image/jpeg',
      disposition: `inline; filename="result-${jobId}.jpg"`,
    });
  }
}
