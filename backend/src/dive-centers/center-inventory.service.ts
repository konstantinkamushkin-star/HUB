import {
  BadRequestException,
  ConflictException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { DiveCentersService } from './dive-centers.service';

const ITEM_SELECT = `
  id, dive_center_id AS "diveCenterId", name, category, status, "condition" AS condition,
  location, size, notes, issued_to_name AS "issuedToName", due_at AS "dueAt",
  checkout_notes AS "checkoutNotes", checkout_handed_off_by AS "checkoutHandedOffBy",
  checkout_handed_off_at AS "checkoutHandedOffAt", created_at AS "createdAt"
`;

@Injectable()
export class CenterInventoryService {
  constructor(
    @InjectDataSource()
    private readonly dataSource: DataSource,
    private readonly diveCenters: DiveCentersService,
  ) {}

  async listItems(centerId: string, actorId: string, actorRole?: string) {
    await this.diveCenters.assertCanManageCenterForMobileAdmin(
      actorId,
      actorRole,
      centerId,
    );
    const rows = await this.dataSource.query(
      `
      SELECT ${ITEM_SELECT}
      FROM center_inventory_items
      WHERE dive_center_id = $1::uuid
      ORDER BY created_at DESC
      `,
      [centerId],
    );
    return rows;
  }

  async upsertItem(
    centerId: string,
    body: Record<string, unknown>,
    actorId: string,
    actorRole?: string,
  ) {
    const id = (body.id as string | undefined)?.trim();
    if (id) {
      // Checkout/check-in (status + assignee fields only): roster OK.
      // Catalog field edits (name/category/…) stay owner/billing.
      const existing = await this.dataSource.query(
        `
        SELECT name, category, status, "condition" AS condition, location, size, notes
        FROM center_inventory_items
        WHERE id = $1::uuid AND dive_center_id = $2::uuid
        LIMIT 1
        `,
        [id, centerId],
      );
      if (!existing.length) {
        throw new NotFoundException('Item not found');
      }
      const name =
        body.name !== undefined
          ? String(body.name ?? '').trim()
          : String(existing[0].name ?? '').trim();
      if (!name) {
        throw new BadRequestException('name required');
      }
      if (this.isCatalogFieldMutation(existing[0], body, name)) {
        await this.diveCenters.assertCanMutateCenterInventory(
          actorId,
          actorRole,
          centerId,
        );
      } else {
        await this.diveCenters.assertCanManageCenterForMobileAdmin(
          actorId,
          actorRole,
          centerId,
        );
      }
      return this.updateItemLocked(centerId, id, body, name);
    }
    const name = String(body.name ?? '').trim();
    if (!name) {
      throw new BadRequestException('name required');
    }
    // New SKUs: owner / billing only (roster must not invent catalog rows).
    await this.diveCenters.assertCanMutateCenterInventory(
      actorId,
      actorRole,
      centerId,
    );
    const rows = await this.dataSource.query(
      `
      INSERT INTO center_inventory_items (
        dive_center_id, name, category, status, "condition", location, size, notes,
        issued_to_name, due_at, checkout_notes, checkout_handed_off_by, checkout_handed_off_at
      ) VALUES (
        $1::uuid, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, $13::timestamptz
      )
      RETURNING ${ITEM_SELECT}
      `,
      [
        centerId,
        name,
        body.category ?? 'other',
        body.status ?? 'available',
        body.condition ?? 'good',
        body.location ?? null,
        body.size ?? null,
        body.notes ?? null,
        body.issuedToName ?? null,
        body.dueAt ?? null,
        body.checkoutNotes ?? null,
        body.checkoutHandedOffBy ?? null,
        body.checkoutHandedOffAt ?? null,
      ],
    );
    return rows[0];
  }

  /**
   * True when the patch changes catalog identity fields (not just checkout).
   * Checkout/check-in may flip available↔issued and assignee metadata only.
   */
  private isCatalogFieldMutation(
    existing: Record<string, unknown>,
    body: Record<string, unknown>,
    nextName: string,
  ): boolean {
    const norm = (v: unknown) =>
      v === null || v === undefined ? '' : String(v).trim();
    if (norm(nextName) !== norm(existing.name)) return true;
    if (
      body.category !== undefined &&
      norm(body.category) !== norm(existing.category)
    ) {
      return true;
    }
    if (
      body.condition !== undefined &&
      norm(body.condition) !== norm(existing.condition)
    ) {
      return true;
    }
    if (
      body.location !== undefined &&
      norm(body.location) !== norm(existing.location)
    ) {
      return true;
    }
    if (body.size !== undefined && norm(body.size) !== norm(existing.size)) {
      return true;
    }
    if (body.notes !== undefined && norm(body.notes) !== norm(existing.notes)) {
      return true;
    }
    const curStatus = norm(existing.status).toLowerCase();
    const nextStatus = norm(body.status ?? existing.status).toLowerCase();
    if (nextStatus === curStatus) {
      return false;
    }
    const checkoutFlip =
      (curStatus === 'available' && nextStatus === 'issued') ||
      (curStatus === 'issued' && nextStatus === 'available');
    // Retired / maintenance / other statuses remain owner-only.
    return !checkoutFlip;
  }

  /**
   * Serialize status transitions so concurrent checkouts cannot both succeed.
   * Checkout (→ issued) requires current status=available; check-in (→ available
   * from issued) requires status=issued. Conflict → 409.
   */
  private async updateItemLocked(
    centerId: string,
    id: string,
    body: Record<string, unknown>,
    name: string,
  ) {
    return this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `
        SELECT id, name, category, status, "condition" AS condition,
               location, size, notes, issued_to_name AS "issuedToName",
               due_at AS "dueAt", checkout_notes AS "checkoutNotes",
               checkout_handed_off_by AS "checkoutHandedOffBy",
               checkout_handed_off_at AS "checkoutHandedOffAt"
        FROM center_inventory_items
        WHERE id = $1::uuid AND dive_center_id = $2::uuid
        FOR UPDATE
        `,
        [id, centerId],
      );
      if (!locked.length) {
        throw new NotFoundException('Item not found');
      }
      const cur = locked[0] as Record<string, unknown>;
      // Merge: omitted keys keep existing values (partial PATCH must not wipe/reset).
      const nextName =
        body.name !== undefined ? String(body.name ?? '').trim() : String(cur.name ?? '');
      if (!nextName) {
        throw new BadRequestException('name required');
      }
      const nextCategory =
        body.category !== undefined
          ? (body.category ?? 'other')
          : (cur.category ?? 'other');
      const nextStatus =
        body.status !== undefined
          ? (body.status ?? cur.status ?? 'available')
          : (cur.status ?? 'available');
      const nextCondition =
        body.condition !== undefined
          ? (body.condition ?? 'good')
          : (cur.condition ?? 'good');
      const nextLocation =
        body.location !== undefined ? (body.location ?? null) : (cur.location ?? null);
      const nextSize =
        body.size !== undefined ? (body.size ?? null) : (cur.size ?? null);
      const nextNotes =
        body.notes !== undefined ? (body.notes ?? null) : (cur.notes ?? null);
      const nextIssuedToName =
        body.issuedToName !== undefined
          ? (body.issuedToName ?? null)
          : (cur.issuedToName ?? null);
      const nextDueAt =
        body.dueAt !== undefined ? (body.dueAt ?? null) : (cur.dueAt ?? null);
      const nextCheckoutNotes =
        body.checkoutNotes !== undefined
          ? (body.checkoutNotes ?? null)
          : (cur.checkoutNotes ?? null);
      const nextHandedOffBy =
        body.checkoutHandedOffBy !== undefined
          ? (body.checkoutHandedOffBy ?? null)
          : (cur.checkoutHandedOffBy ?? null);
      const nextHandedOffAt =
        body.checkoutHandedOffAt !== undefined
          ? (body.checkoutHandedOffAt ?? null)
          : (cur.checkoutHandedOffAt ?? null);

      const currentStatus = String(cur.status ?? '')
        .trim()
        .toLowerCase();
      const nextStatusNorm = String(nextStatus).trim().toLowerCase();

      let statusPredicate = '';
      if (nextStatusNorm === 'issued' && currentStatus !== 'issued') {
        // Checkout: only win if still available.
        statusPredicate = ` AND LOWER(COALESCE(status, '')) = 'available'`;
      } else if (
        nextStatusNorm === 'available' &&
        currentStatus === 'issued'
      ) {
        // Check-in: only win if still issued.
        statusPredicate = ` AND LOWER(COALESCE(status, '')) = 'issued'`;
      }

      const rows = await manager.query(
        `
        UPDATE center_inventory_items SET
          name = $2,
          category = $3,
          status = $4,
          "condition" = $5,
          location = $6,
          size = $7,
          notes = $8,
          issued_to_name = $9,
          due_at = $10,
          checkout_notes = $11,
          checkout_handed_off_by = $12,
          checkout_handed_off_at = $13::timestamptz
        WHERE id = $1::uuid AND dive_center_id = $14::uuid${statusPredicate}
        RETURNING ${ITEM_SELECT}
        `,
        [
          id,
          nextName || name,
          nextCategory,
          nextStatus,
          nextCondition,
          nextLocation,
          nextSize,
          nextNotes,
          nextIssuedToName,
          nextDueAt,
          nextCheckoutNotes,
          nextHandedOffBy,
          nextHandedOffAt,
          centerId,
        ],
      );
      if (!rows.length) {
        throw new ConflictException(
          'Inventory item status changed concurrently; refresh and retry',
        );
      }
      return rows[0];
    });
  }

  async deleteItem(
    itemId: string,
    actorId: string,
    actorRole?: string,
  ): Promise<void> {
    const preview = await this.dataSource.query(
      `SELECT dive_center_id FROM center_inventory_items WHERE id = $1::uuid`,
      [itemId],
    );
    if (!preview.length) throw new NotFoundException('Item not found');
    const centerId = String(preview[0].dive_center_id);
    await this.diveCenters.assertCanMutateCenterInventory(
      actorId,
      actorRole,
      centerId,
    );
    // Serialize with checkout: do not erase custody while status=issued.
    await this.dataSource.transaction(async (manager) => {
      const locked = await manager.query(
        `
        SELECT id, status
        FROM center_inventory_items
        WHERE id = $1::uuid AND dive_center_id = $2::uuid
        FOR UPDATE
        `,
        [itemId, centerId],
      );
      if (!locked.length) {
        throw new NotFoundException('Item not found');
      }
      const status = String(locked[0].status ?? '')
        .trim()
        .toLowerCase();
      if (status === 'issued') {
        throw new ConflictException(
          'Check in the item before deleting it from inventory',
        );
      }
      await manager.query(
        `DELETE FROM center_inventory_items WHERE id = $1::uuid`,
        [itemId],
      );
    });
  }

  async listTickets(centerId: string, actorId: string, actorRole?: string) {
    await this.diveCenters.assertCanManageCenterForMobileAdmin(
      actorId,
      actorRole,
      centerId,
    );
    return this.dataSource.query(
      `
      SELECT id, dive_center_id AS "diveCenterId", item_id AS "itemId", item_name AS "itemName",
             title, status, priority, description, checklist, signed_by AS "signedBy",
             signed_at AS "signedAt", started_at AS "startedAt", completed_at AS "completedAt",
             events, created_at AS "createdAt"
      FROM center_inventory_tickets
      WHERE dive_center_id = $1::uuid
      ORDER BY created_at DESC
      `,
      [centerId],
    );
  }

  async upsertTicket(
    centerId: string,
    body: Record<string, unknown>,
    actorId: string,
    actorRole?: string,
  ) {
    // Maintenance tickets are day-to-day ops — roster instructors may file/update.
    await this.diveCenters.assertCanManageCenterForMobileAdmin(
      actorId,
      actorRole,
      centerId,
    );
    const id = (body.id as string | undefined)?.trim();
    if (id) {
      // Partial PATCH: omit keys keep existing values (do not clear checklist/events).
      const existing = await this.dataSource.query(
        `
        SELECT title, status, priority, description, checklist, signed_by AS "signedBy",
               signed_at AS "signedAt", started_at AS "startedAt",
               completed_at AS "completedAt", events
        FROM center_inventory_tickets
        WHERE id = $1::uuid AND dive_center_id = $2::uuid
        LIMIT 1
        `,
        [id, centerId],
      );
      if (!existing.length) throw new NotFoundException('Ticket not found');
      const cur = existing[0] as Record<string, unknown>;
      const nextTitle =
        body.title !== undefined
          ? String(body.title ?? '').trim()
          : String(cur.title ?? '');
      if (!nextTitle) {
        throw new BadRequestException('itemId and title required');
      }
      const nextStatus = body.status !== undefined ? body.status : cur.status;
      const nextPriority =
        body.priority !== undefined ? body.priority : cur.priority;
      const nextDescription =
        body.description !== undefined
          ? (body.description ?? null)
          : (cur.description ?? null);
      const nextChecklist =
        body.checklist !== undefined ? body.checklist : (cur.checklist ?? []);
      const nextSignedBy =
        body.signedBy !== undefined
          ? (body.signedBy ?? null)
          : (cur.signedBy ?? null);
      const nextSignedAt =
        body.signedAt !== undefined
          ? (body.signedAt ?? null)
          : (cur.signedAt ?? null);
      const nextStartedAt =
        body.startedAt !== undefined
          ? (body.startedAt ?? null)
          : (cur.startedAt ?? null);
      const nextCompletedAt =
        body.completedAt !== undefined
          ? (body.completedAt ?? null)
          : (cur.completedAt ?? null);
      const nextEvents =
        body.events !== undefined ? body.events : (cur.events ?? []);
      const rows = await this.dataSource.query(
        `
        UPDATE center_inventory_tickets SET
          title = $2,
          status = COALESCE($3, status),
          priority = COALESCE($4, priority),
          description = $5,
          checklist = $6::jsonb,
          signed_by = $7,
          signed_at = $8::timestamptz,
          started_at = $9::timestamptz,
          completed_at = $10::timestamptz,
          events = $11::jsonb
        WHERE id = $1::uuid AND dive_center_id = $12::uuid
        RETURNING id, item_id AS "itemId", item_name AS "itemName", title, status, priority,
          description, checklist, events, created_at AS "createdAt"
        `,
        [
          id,
          nextTitle,
          nextStatus,
          nextPriority,
          nextDescription,
          JSON.stringify(nextChecklist ?? []),
          nextSignedBy,
          nextSignedAt,
          nextStartedAt,
          nextCompletedAt,
          JSON.stringify(nextEvents ?? []),
          centerId,
        ],
      );
      if (!rows.length) throw new NotFoundException('Ticket not found');
      return rows[0];
    }

    const itemId = String(body.itemId ?? '').trim();
    const title = String(body.title ?? '').trim();
    if (!itemId || !title) {
      throw new BadRequestException('itemId and title required');
    }
    const itemRows = await this.dataSource.query(
      `SELECT id, name FROM center_inventory_items
       WHERE id = $1::uuid AND dive_center_id = $2::uuid LIMIT 1`,
      [itemId, centerId],
    );
    if (!itemRows.length) {
      throw new BadRequestException(
        'itemId does not belong to this dive center',
      );
    }
    const itemName = String(itemRows[0].name ?? '').trim() || 'item';
    const rows = await this.dataSource.query(
      `
      INSERT INTO center_inventory_tickets (
        dive_center_id, item_id, item_name, title, status, priority, description, checklist, events
      ) VALUES ($1::uuid, $2::uuid, $3, $4, $5, $6, $7, $8::jsonb, $9::jsonb)
      RETURNING id, item_id AS "itemId", item_name AS "itemName", title, status, priority,
        description, checklist, events, created_at AS "createdAt"
      `,
      [
        centerId,
        itemId,
        itemName,
        title,
        body.status ?? 'open',
        body.priority ?? 'medium',
        body.description ?? null,
        JSON.stringify(body.checklist ?? []),
        JSON.stringify(body.events ?? []),
      ],
    );
    return rows[0];
  }
}
