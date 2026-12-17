import {
  BadRequestException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { DiveCentersService } from './dive-centers.service';

@Injectable()
export class CenterGearService {
  constructor(
    @InjectDataSource()
    private readonly dataSource: DataSource,
    private readonly diveCenters: DiveCentersService,
  ) {}

  async list(centerId: string, actorId: string, actorRole?: string) {
    await this.diveCenters.assertCanManageCenterForMobileAdmin(
      actorId,
      actorRole,
      centerId,
    );
    const rows = await this.dataSource.query(
      `
      SELECT id, dive_center_id AS "diveCenterId", name, category, manufacturer, status, "condition" AS condition,
             payload, created_at AS "createdAt", updated_at AS "updatedAt"
      FROM center_gear_items
      WHERE dive_center_id = $1::uuid
      ORDER BY updated_at DESC
      `,
      [centerId],
    );
    return rows.map((r: Record<string, unknown>) => this.mapRow(r));
  }

  /**
   * Public booking catalog: available rental gear for a dive center.
   * Does not require admin role (divers need this during booking).
   */
  async listAvailableForBooking(centerId: string) {
    const centers = await this.dataSource.query(
      `SELECT id FROM dive_centers WHERE id = $1::uuid AND deleted_at IS NULL LIMIT 1`,
      [centerId],
    );
    if (!centers.length) {
      throw new NotFoundException('Dive center not found');
    }
    const rows = await this.dataSource.query(
      `
      SELECT id, dive_center_id AS "diveCenterId", name, category, manufacturer, status, "condition" AS condition,
             payload, created_at AS "createdAt", updated_at AS "updatedAt"
      FROM center_gear_items
      WHERE dive_center_id = $1::uuid
        AND LOWER(COALESCE(status, '')) = 'available'
      ORDER BY name ASC
      `,
      [centerId],
    );
    return rows.map((r: Record<string, unknown>) => {
      const mapped = this.mapRow(r);
      const payload = (r.payload as Record<string, unknown>) ?? {};
      const rawPrice = payload.price ?? payload.rentalPrice ?? payload.rental_price;
      const priceNum =
        rawPrice === null || rawPrice === undefined || rawPrice === ''
          ? null
          : Number(rawPrice);
      const price =
        priceNum !== null && Number.isFinite(priceNum) && priceNum > 0
          ? priceNum
          : null;
      const currencyRaw =
        typeof payload.currency === 'string'
          ? payload.currency.trim().toUpperCase()
          : '';
      return {
        id: mapped.id,
        name: mapped.name,
        category: mapped.category,
        size: mapped.size ?? null,
        /** null = quoted by center; never invent $0 as a real rate */
        price,
        currency: price !== null ? currencyRaw || 'USD' : null,
        status: mapped.status,
      };
    });
  }

  async create(
    centerId: string,
    body: {
      name: string;
      category?: string;
      manufacturer?: string | null;
      status?: string;
      condition?: string;
    },
    actorId: string,
    actorRole?: string,
  ) {
    // Same bar as inventory: roster instructors may list SKUs, not create them.
    await this.diveCenters.assertCanMutateCenterInventory(
      actorId,
      actorRole,
      centerId,
    );
    const name = body.name?.trim();
    if (!name) {
      throw new BadRequestException('name is required');
    }
    const rows = await this.dataSource.query(
      `
      INSERT INTO center_gear_items (
        dive_center_id, name, category, manufacturer, status, "condition", payload
      ) VALUES ($1::uuid, $2, $3, $4, $5, $6, '{}'::jsonb)
      RETURNING id, dive_center_id AS "diveCenterId", name, category, manufacturer, status, "condition" AS condition,
                payload, created_at AS "createdAt", updated_at AS "updatedAt"
      `,
      [
        centerId,
        name,
        (body.category ?? 'other').trim() || 'other',
        body.manufacturer?.trim() || null,
        (body.status ?? 'available').trim() || 'available',
        (body.condition ?? 'good').trim() || 'good',
      ],
    );
    return this.mapRow(rows[0]);
  }

  async patchStatus(
    gearId: string,
    status: string,
    actorId: string,
    actorRole?: string,
  ) {
    const g = await this.dataSource.query(
      `
      SELECT id, dive_center_id, status, payload
      FROM center_gear_items
      WHERE id = $1::uuid
      LIMIT 1
      `,
      [gearId],
    );
    if (!g.length) {
      throw new NotFoundException('Gear item not found');
    }
    const centerId = String(g[0].dive_center_id);
    // Status flips affect booking availability — owner/billing only.
    await this.diveCenters.assertCanMutateCenterInventory(
      actorId,
      actorRole,
      centerId,
    );
    const next = status.trim().toLowerCase();
    const payload =
      g[0].payload && typeof g[0].payload === 'object'
        ? (g[0].payload as Record<string, unknown>)
        : {};
    const reservedBookingId = String(payload.reservedBookingId ?? '').trim();
    // Soft-hold for an active booking — only booking release/cancel clears it.
    if (
      reservedBookingId &&
      next !== 'reserved' &&
      next !== String(g[0].status ?? '').trim().toLowerCase()
    ) {
      throw new BadRequestException(
        `Gear item is held by booking ${reservedBookingId}; wait for release or cancel the booking before changing status`,
      );
    }
    const rows = await this.dataSource.query(
      `
      UPDATE center_gear_items
      SET status = $2, updated_at = NOW()
      WHERE id = $1::uuid
      RETURNING id, dive_center_id AS "diveCenterId", name, category, manufacturer, status, "condition" AS condition,
                payload, created_at AS "createdAt", updated_at AS "updatedAt"
      `,
      [gearId, status.trim()],
    );
    return this.mapRow(rows[0]);
  }

  private mapRow(row: Record<string, unknown>) {
    const payload = (row.payload as Record<string, unknown>) ?? {};
    return {
      id: row.id,
      diveCenterId: row.diveCenterId,
      name: row.name,
      category: row.category,
      manufacturer: row.manufacturer,
      status: row.status,
      condition: row.condition,
      description: payload.description ?? '',
      model: payload.model ?? null,
      size: payload.size ?? null,
      sizes: payload.sizes ?? [],
      photos: payload.photos ?? [],
      createdAt: row.createdAt,
      updatedAt: row.updatedAt,
    };
  }
}
