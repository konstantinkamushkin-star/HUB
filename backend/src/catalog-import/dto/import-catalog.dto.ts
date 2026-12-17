import { IsBoolean, IsIn, IsOptional, IsString, IsUrl, MaxLength } from 'class-validator';

export class ImportCatalogFromUrlDto {
  @IsIn(['dive_centers', 'shops'])
  kind: 'dive_centers' | 'shops';

  @IsUrl({ require_protocol: true })
  @MaxLength(2000)
  url: string;

  /** Replace existing rows with the same external_import_key */
  @IsOptional()
  @IsBoolean()
  upsert?: boolean;

  /** Geocode addresses via Nominatim (slower, recommended) */
  @IsOptional()
  @IsBoolean()
  geocode?: boolean;
}

export class ImportCatalogFromTextDto {
  @IsIn(['dive_centers', 'shops'])
  kind: 'dive_centers' | 'shops';

  @IsString()
  @MaxLength(5_000_000)
  csvText: string;

  @IsOptional()
  @IsBoolean()
  upsert?: boolean;

  @IsOptional()
  @IsBoolean()
  geocode?: boolean;
}
