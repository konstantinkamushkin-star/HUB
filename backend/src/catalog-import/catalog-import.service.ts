import { BadRequestException, Injectable, Logger } from '@nestjs/common';
import { InjectRepository } from '@nestjs/typeorm';
import { DataSource, Repository } from 'typeorm';
import { DiveCenterEntity } from '../dive-centers/entities/dive-center.entity';
import { ShopEntity } from '../shops/entities/shop.entity';
import { DiveCenterStatus, VerificationStatus } from '../common/statuses';
import {
  CatalogKind,
  ParsedCatalogEntity as ParsedCatalogRow,
  googleSheetExportUrl,
  parseCatalogCsv,
} from './catalog-sheet.parser';
import { assertGoogleSheetFetchUrl } from '../common/ssrf.util';

export type CatalogImportResult = {
  kind: CatalogKind;
  parsed: number;
  created: number;
  updated: number;
  skipped: number;
  failed: number;
  geocoded: number;
  errors: string[];
  sample: Array<{ name: string; city: string | null; id?: string }>;
};

type GeoPoint = { lat: number; lng: number };

@Injectable()
export class CatalogImportService {
  private readonly logger = new Logger(CatalogImportService.name);
  private readonly geoCache = new Map<string, GeoPoint | null>();

  constructor(
    @InjectRepository(DiveCenterEntity)
    private readonly diveCenterRepo: Repository<DiveCenterEntity>,
    @InjectRepository(ShopEntity)
    private readonly shopRepo: Repository<ShopEntity>,
    private readonly dataSource: DataSource,
  ) {}

  async importFromGoogleSheetUrl(opts: {
    kind: CatalogKind;
    url: string;
    upsert?: boolean;
    geocode?: boolean;
  }): Promise<CatalogImportResult> {
    const exportUrl = googleSheetExportUrl(opts.url);
    const csvText = await this.fetchCsv(exportUrl);
    return this.importFromCsvText({
      kind: opts.kind,
      csvText,
      upsert: opts.upsert ?? true,
      geocode: opts.geocode ?? true,
    });
  }

  async importFromCsvText(opts: {
    kind: CatalogKind;
    csvText: string;
    upsert?: boolean;
    geocode?: boolean;
  }): Promise<CatalogImportResult> {
    if (!opts.csvText?.trim()) {
      throw new BadRequestException('Пустой CSV');
    }
    const rows = parseCatalogCsv(opts.csvText, opts.kind);
    if (rows.length === 0) {
      throw new BadRequestException('Не удалось распознать ни одной записи в файле');
    }
    return this.persistRows(opts.kind, rows, {
      upsert: opts.upsert ?? true,
      geocode: opts.geocode ?? true,
    });
  }

  private async fetchCsv(url: string): Promise<string> {
    try {
      let current = assertGoogleSheetFetchUrl(url).href;
      let res: Response | null = null;
      for (let hop = 0; hop < 5; hop++) {
        assertGoogleSheetFetchUrl(current);
        res = await fetch(current, {
          headers: {
            'User-Agent': 'DiveHubCatalogImport/1.0',
            Accept: 'text/csv,text/plain,*/*',
          },
          redirect: 'manual',
        });
        if (res.status >= 300 && res.status < 400) {
          const loc = res.headers.get('location');
          if (!loc) {
            throw new BadRequestException('Redirect without Location');
          }
          current = new URL(loc, current).href;
          continue;
        }
        break;
      }
      if (!res || !res.ok) {
        throw new BadRequestException(
          `Не удалось скачать таблицу (HTTP ${res?.status ?? 'n/a'}). Проверьте, что лист открыт по ссылке.`,
        );
      }
      const text = await res.text();
      if (/<!DOCTYPE html|<html/i.test(text.slice(0, 200))) {
        throw new BadRequestException(
          'Google вернул HTML вместо CSV — откройте доступ к таблице «всем, у кого есть ссылка».',
        );
      }
      return text;
    } catch (e) {
      if (e instanceof BadRequestException) throw e;
      throw new BadRequestException(
        `Ошибка загрузки таблицы: ${e instanceof Error ? e.message : String(e)}`,
      );
    }
  }

  private async persistRows(
    kind: CatalogKind,
    rows: ParsedCatalogRow[],
    opts: { upsert: boolean; geocode: boolean },
  ): Promise<CatalogImportResult> {
    const result: CatalogImportResult = {
      kind,
      parsed: rows.length,
      created: 0,
      updated: 0,
      skipped: 0,
      failed: 0,
      geocoded: 0,
      errors: [],
      sample: [],
    };

    for (const row of rows) {
      try {
        let geo: GeoPoint | null = null;
        if (opts.geocode) {
          geo = await this.geocodeAddress(row.address, row.city, row.country);
          if (geo) result.geocoded++;
        }
        // Fallback city centroids so map/search still works without geocode
        if (!geo) {
          geo = this.cityFallback(row.city);
        }

        if (kind === 'dive_centers') {
          const saved = await this.upsertDiveCenter(row, geo, opts.upsert);
          if (saved.action === 'created') result.created++;
          else if (saved.action === 'updated') result.updated++;
          else result.skipped++;
          if (result.sample.length < 8) {
            result.sample.push({ name: row.name, city: row.city, id: saved.id });
          }
        } else {
          const saved = await this.upsertShop(row, geo, opts.upsert);
          if (saved.action === 'created') result.created++;
          else if (saved.action === 'updated') result.updated++;
          else result.skipped++;
          if (result.sample.length < 8) {
            result.sample.push({ name: row.name, city: row.city, id: saved.id });
          }
        }
      } catch (e) {
        result.failed++;
        const msg = `${row.name}: ${e instanceof Error ? e.message : String(e)}`;
        this.logger.warn(msg);
        if (result.errors.length < 25) result.errors.push(msg);
      }
    }

    return result;
  }

  private cityFallback(city: string | null): GeoPoint {
    const c = (city || '').toLowerCase();
    if (c.includes('петербург') || c.includes('спб') || c.includes('petersburg')) {
      return { lat: 59.9343, lng: 30.3351 };
    }
    if (c.includes('химки')) return { lat: 55.8887, lng: 37.4305 };
    if (c.includes('жуковский')) return { lat: 55.5975, lng: 38.1203 };
    // Moscow default
    return { lat: 55.7558, lng: 37.6173 };
  }

  private async geocodeAddress(
    address: string | null,
    city: string | null,
    country: string | null,
  ): Promise<GeoPoint | null> {
    const query = [address, city, country || 'Russia'].filter(Boolean).join(', ');
    if (!query || query.length < 5) return null;
    const cacheKey = query.toLowerCase();
    if (this.geoCache.has(cacheKey)) return this.geoCache.get(cacheKey) ?? null;

    try {
      await this.sleep(1100);
      const url = new URL('https://nominatim.openstreetmap.org/search');
      url.searchParams.set('q', query);
      url.searchParams.set('format', 'json');
      url.searchParams.set('limit', '1');
      url.searchParams.set('addressdetails', '0');
      const res = await fetch(url.toString(), {
        headers: {
          'User-Agent': 'DiveHub/1.0 (catalog import geocoding; contact@divehub.app)',
          Accept: 'application/json',
        },
      });
      if (!res.ok) {
        this.geoCache.set(cacheKey, null);
        return null;
      }
      const data = (await res.json()) as Array<{ lat: string; lon: string }>;
      if (!data?.length) {
        this.geoCache.set(cacheKey, null);
        return null;
      }
      const point = { lat: parseFloat(data[0].lat), lng: parseFloat(data[0].lon) };
      if (!Number.isFinite(point.lat) || !Number.isFinite(point.lng)) {
        this.geoCache.set(cacheKey, null);
        return null;
      }
      this.geoCache.set(cacheKey, point);
      return point;
    } catch (e) {
      this.logger.warn(`Geocode failed for "${query}": ${e instanceof Error ? e.message : e}`);
      this.geoCache.set(cacheKey, null);
      return null;
    }
  }

  private sleep(ms: number): Promise<void> {
    return new Promise((r) => setTimeout(r, ms));
  }

  private async upsertDiveCenter(
    row: ParsedCatalogRow,
    geo: GeoPoint,
    upsert: boolean,
  ): Promise<{ action: 'created' | 'updated' | 'skipped'; id: string }> {
    const existing = await this.diveCenterRepo.findOne({
      where: { external_import_key: row.externalImportKey },
    });

    if (existing && !upsert) {
      return { action: 'skipped', id: existing.id };
    }

    if (existing) {
      await this.dataSource.query(
        `
        UPDATE dive_centers SET
          name = $1,
          description = $2,
          location = ST_SetSRID(ST_MakePoint($3, $4), 4326)::geography,
          country = $5,
          city = $6,
          address = $7,
          phone = $8,
          email = $9,
          website = $10,
          photo_urls = $11,
          certification_agency = $12,
          listing_only = true,
          data_source = 'open_sources',
          is_active = true,
          status = $13,
          verification_status = $14,
          updated_at = NOW()
        WHERE id = $15
        `,
        [
          row.name,
          row.description,
          geo.lng,
          geo.lat,
          row.country,
          row.city,
          row.address,
          row.phone,
          row.email,
          row.website,
          row.photoUrls,
          row.certificationAgency,
          DiveCenterStatus.VERIFIED,
          VerificationStatus.UNVERIFIED,
          existing.id,
        ],
      );
      return { action: 'updated', id: existing.id };
    }

    const inserted = await this.dataSource.query(
      `
      INSERT INTO dive_centers (
        name, description, location, country, city, address,
        phone, email, website, photo_urls, certification_agency,
        services, listing_only, data_source, external_import_key,
        is_active, status, verification_status, average_rating, review_count
      ) VALUES (
        $1, $2, ST_SetSRID(ST_MakePoint($3, $4), 4326)::geography,
        $5, $6, $7, $8, $9, $10, $11, $12,
        '{}', true, 'open_sources', $13,
        true, $14, $15, 0, 0
      ) RETURNING id
      `,
      [
        row.name,
        row.description,
        geo.lng,
        geo.lat,
        row.country,
        row.city,
        row.address,
        row.phone,
        row.email,
        row.website,
        row.photoUrls,
        row.certificationAgency,
        row.externalImportKey,
        DiveCenterStatus.VERIFIED,
        VerificationStatus.UNVERIFIED,
      ],
    );
    return { action: 'created', id: inserted[0].id };
  }

  private async upsertShop(
    row: ParsedCatalogRow,
    geo: GeoPoint,
    upsert: boolean,
  ): Promise<{ action: 'created' | 'updated' | 'skipped'; id: string }> {
    const existing = await this.shopRepo.findOne({
      where: { external_import_key: row.externalImportKey },
    });

    if (existing && !upsert) {
      return { action: 'skipped', id: existing.id };
    }

    if (existing) {
      await this.dataSource.query(
        `
        UPDATE shops SET
          name = $1,
          description = $2,
          location = ST_SetSRID(ST_MakePoint($3, $4), 4326)::geography,
          country = $5,
          city = $6,
          address = $7,
          phone = $8,
          email = $9,
          website = $10,
          photo_urls = $11,
          type = 'offline',
          listing_only = true,
          data_source = 'open_sources',
          is_active = true,
          verification_status = $12,
          updated_at = NOW()
        WHERE id = $13
        `,
        [
          row.name,
          row.description,
          geo.lng,
          geo.lat,
          row.country,
          row.city,
          row.address,
          row.phone,
          row.email,
          row.website,
          row.photoUrls,
          VerificationStatus.UNVERIFIED,
          existing.id,
        ],
      );
      return { action: 'updated', id: existing.id };
    }

    const inserted = await this.dataSource.query(
      `
      INSERT INTO shops (
        name, description, type, location, country, city, address,
        phone, email, website, photo_urls,
        listing_only, data_source, external_import_key,
        is_active, verification_status, average_rating, review_count, brands, service_available
      ) VALUES (
        $1, $2, 'offline', ST_SetSRID(ST_MakePoint($3, $4), 4326)::geography,
        $5, $6, $7, $8, $9, $10, $11,
        true, 'open_sources', $12,
        true, $13, 0, 0, '{}', false
      ) RETURNING id
      `,
      [
        row.name,
        row.description,
        geo.lng,
        geo.lat,
        row.country,
        row.city,
        row.address,
        row.phone,
        row.email,
        row.website,
        row.photoUrls,
        row.externalImportKey,
        VerificationStatus.UNVERIFIED,
      ],
    );
    return { action: 'created', id: inserted[0].id };
  }
}
