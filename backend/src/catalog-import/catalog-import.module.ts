import { Module } from '@nestjs/common';
import { TypeOrmModule } from '@nestjs/typeorm';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { CatalogImportService } from './catalog-import.service';
import { AdminCatalogImportController } from './admin-catalog-import.controller';

@Module({
  imports: [TypeOrmModule.forFeature([DiveCenterEntity, ShopEntity])],
  controllers: [AdminCatalogImportController],
  providers: [CatalogImportService],
  exports: [CatalogImportService],
})
export class CatalogImportModule {}
