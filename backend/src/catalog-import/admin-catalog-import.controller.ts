import {
  Body,
  Controller,
  Post,
  UploadedFile,
  UseGuards,
  UseInterceptors,
} from '@nestjs/common';
import { FileInterceptor } from '@nestjs/platform-express';
import { ApiBearerAuth, ApiConsumes, ApiOperation, ApiTags } from '@nestjs/swagger';
import { readFile } from 'fs/promises';
import { JwtAuthGuard } from '../auth/guards/jwt-auth.guard';
import { PermissionsGuard } from '../auth/rbac/permissions.guard';
import { RequirePermissions } from '../auth/rbac/permissions.decorator';
import { Permission } from '../auth/rbac/permissions';
import {
  createTempDiskStorage,
  unlinkQuiet,
} from '../common/upload/temp-disk.storage';
import { CatalogImportService } from './catalog-import.service';
import {
  ImportCatalogFromTextDto,
  ImportCatalogFromUrlDto,
} from './dto/import-catalog.dto';

@ApiTags('admin-catalog-import')
@Controller('admin/catalog/import')
@UseGuards(JwtAuthGuard, PermissionsGuard)
@ApiBearerAuth()
export class AdminCatalogImportController {
  constructor(private readonly catalogImport: CatalogImportService) {}

  @Post('url')
  @ApiOperation({
    summary:
      'Импорт дайв-центров или магазинов из Google Sheets (CSV export) — listing_only, без бронирования',
  })
  @RequirePermissions(Permission.MODERATE_CONTENT)
  importFromUrl(@Body() dto: ImportCatalogFromUrlDto) {
    return this.catalogImport.importFromGoogleSheetUrl({
      kind: dto.kind,
      url: dto.url,
      upsert: dto.upsert ?? true,
      geocode: dto.geocode ?? true,
    });
  }

  @Post('csv-text')
  @ApiOperation({ summary: 'Импорт из CSV-текста (вставка содержимого файла)' })
  @RequirePermissions(Permission.MODERATE_CONTENT)
  importFromText(@Body() dto: ImportCatalogFromTextDto) {
    return this.catalogImport.importFromCsvText({
      kind: dto.kind,
      csvText: dto.csvText,
      upsert: dto.upsert ?? true,
      geocode: dto.geocode ?? true,
    });
  }

  @Post('file')
  @ApiConsumes('multipart/form-data')
  @ApiOperation({ summary: 'Импорт из загруженного CSV/TSV файла' })
  @RequirePermissions(Permission.MODERATE_CONTENT)
  @UseInterceptors(
    FileInterceptor('file', {
      storage: createTempDiskStorage('divehub-catalog-import'),
      limits: { fileSize: 8 * 1024 * 1024 },
    }),
  )
  async importFromFile(
    @UploadedFile() file: Express.Multer.File,
    @Body('kind') kind: string,
    @Body('upsert') upsert?: string,
    @Body('geocode') geocode?: string,
  ) {
    if (!file || (!file.path && !file.buffer?.length)) {
      return { error: 'Файл не передан' };
    }
    try {
      const buf = file.path
        ? await readFile(file.path)
        : Buffer.from(file.buffer);
      if (!buf.length) {
        return { error: 'Файл не передан' };
      }
      const resolvedKind = kind === 'shops' ? 'shops' : 'dive_centers';
      const csvText = buf.toString('utf8');
      return await this.catalogImport.importFromCsvText({
        kind: resolvedKind,
        csvText,
        upsert: upsert !== 'false' && upsert !== '0',
        geocode: geocode !== 'false' && geocode !== '0',
      });
    } finally {
      await unlinkQuiet(file.path);
    }
  }
}
