import {
  BadRequestException,
  ForbiddenException,
  Injectable,
  NotFoundException,
} from '@nestjs/common';
import { InjectDataSource } from '@nestjs/typeorm';
import { DataSource } from 'typeorm';
import { isAdminRole } from '../auth/rbac/admin-roles';
import { Permission, ROLE_PERMISSIONS } from '../auth/rbac/permissions';
import {
  assertShopOrderHonesty,
  assertShopRevenueTransitionAllowed,
} from './shop-order-honesty.util';

@Injectable()
export class ShopCommerceService {
  constructor(
    @InjectDataSource()
    private readonly dataSource: DataSource,
  ) {}

  private async assertShopOwner(
    shopId: string,
    userId: string,
    role?: string,
  ) {
    // Staff commerce mutate: ADMIN/SUPER_ADMIN only (MANAGE_INTEGRATIONS).
    if (isAdminRole(role)) {
      const perms = ROLE_PERMISSIONS[role] ?? [];
      if (!perms.includes(Permission.MANAGE_INTEGRATIONS)) {
        throw new ForbiddenException(
          'MANAGE_INTEGRATIONS permission required to manage shop commerce as staff',
        );
      }
      const s = await this.dataSource.query(
        `SELECT id FROM shops WHERE id = $1::uuid LIMIT 1`,
        [shopId],
      );
      if (!s.length) throw new NotFoundException('Shop not found');
      return;
    }
    const rows = await this.dataSource.query(
      `SELECT owner_id FROM shops WHERE id = $1::uuid LIMIT 1`,
      [shopId],
    );
    if (!rows.length) throw new NotFoundException('Shop not found');
    if (String(rows[0].owner_id ?? '') !== userId) {
      throw new ForbiddenException('Not the shop owner');
    }
  }

  async listProducts(shopId: string, userId: string, role?: string) {
    await this.assertShopOwner(shopId, userId, role);
    return this.dataSource.query(
      `
      SELECT id, shop_id AS "shopId", name, price::float8 AS price, stock, status, updated_at AS "updatedAt"
      FROM shop_products WHERE shop_id = $1::uuid ORDER BY updated_at DESC
      `,
      [shopId],
    );
  }

  async upsertProduct(
    shopId: string,
    body: Record<string, unknown>,
    userId: string,
    role?: string,
  ) {
    await this.assertShopOwner(shopId, userId, role);
    const id = (body.id as string | undefined)?.trim();
    if (id) {
      const existing = await this.dataSource.query(
        `
        SELECT name, price::float8 AS price, stock, status
        FROM shop_products WHERE id = $1::uuid AND shop_id = $2::uuid LIMIT 1
        `,
        [id, shopId],
      );
      if (!existing.length) throw new NotFoundException('Product not found');
      const cur = existing[0] as Record<string, unknown>;
      // Merge omitted fields — status-only / partial PATCH must not zero price/stock.
      const name =
        body.name !== undefined
          ? String(body.name ?? '').trim()
          : String(cur.name ?? '').trim();
      if (!name) throw new BadRequestException('name required');
      const price =
        body.price !== undefined ? Number(body.price) : Number(cur.price ?? 0);
      const stock =
        body.stock !== undefined ? Number(body.stock) : Number(cur.stock ?? 0);
      const status =
        body.status !== undefined
          ? String(body.status ?? 'active')
          : String(cur.status ?? 'active');
      if (!Number.isFinite(price) || price < 0) {
        throw new BadRequestException('price must be a non-negative number');
      }
      if (!Number.isFinite(stock) || stock < 0) {
        throw new BadRequestException('stock must be a non-negative number');
      }
      const rows = await this.dataSource.query(
        `
        UPDATE shop_products SET name = $2, price = $3, stock = $4, status = $5, updated_at = NOW()
        WHERE id = $1::uuid AND shop_id = $6::uuid
        RETURNING id, shop_id AS "shopId", name, price::float8 AS price, stock, status, updated_at AS "updatedAt"
        `,
        [id, name, price, stock, status, shopId],
      );
      if (!rows.length) throw new NotFoundException('Product not found');
      return rows[0];
    }
    const name = String(body.name ?? '').trim();
    if (!name) throw new BadRequestException('name required');
    const price = Number(body.price ?? 0);
    const stock = Number(body.stock ?? 0);
    const status = String(body.status ?? 'active');
    if (!Number.isFinite(price) || price < 0) {
      throw new BadRequestException('price must be a non-negative number');
    }
    if (!Number.isFinite(stock) || stock < 0) {
      throw new BadRequestException('stock must be a non-negative number');
    }
    const rows = await this.dataSource.query(
      `
      INSERT INTO shop_products (shop_id, name, price, stock, status)
      VALUES ($1::uuid, $2, $3, $4, $5)
      RETURNING id, shop_id AS "shopId", name, price::float8 AS price, stock, status, updated_at AS "updatedAt"
      `,
      [shopId, name, price, stock, status],
    );
    return rows[0];
  }

  async listOrders(shopId: string, userId: string, role?: string) {
    await this.assertShopOwner(shopId, userId, role);
    return this.dataSource.query(
      `
      SELECT id, shop_id AS "shopId", customer_name AS "customerName", item_count AS "itemCount",
             total::float8 AS total, status, created_at AS "createdAt"
      FROM shop_orders WHERE shop_id = $1::uuid ORDER BY created_at DESC
      `,
      [shopId],
    );
  }

  async upsertOrder(
    shopId: string,
    body: Record<string, unknown>,
    userId: string,
    role?: string,
  ) {
    await this.assertShopOwner(shopId, userId, role);
    const maxActiveUnitPrice = await this.maxActiveProductPrice(shopId);
    const id = (body.id as string | undefined)?.trim();
    if (id) {
      const existing = await this.dataSource.query(
        `
        SELECT customer_name AS "customerName", item_count AS "itemCount",
               total::float8 AS total, status
        FROM shop_orders WHERE id = $1::uuid AND shop_id = $2::uuid LIMIT 1
        `,
        [id, shopId],
      );
      if (!existing.length) throw new NotFoundException('Order not found');
      const cur = existing[0] as Record<string, unknown>;
      const customerName =
        body.customerName !== undefined
          ? String(body.customerName ?? '').trim()
          : String(cur.customerName ?? '').trim();
      if (!customerName) throw new BadRequestException('customerName required');
      const itemCountRaw =
        body.itemCount !== undefined
          ? Number(body.itemCount)
          : Number(cur.itemCount ?? 1);
      const totalRaw =
        body.total !== undefined ? Number(body.total) : Number(cur.total ?? 0);
      const statusRaw =
        body.status !== undefined
          ? String(body.status ?? 'new')
          : String(cur.status ?? 'new');
      let honest: { itemCount: number; total: number; status: string };
      try {
        honest = assertShopOrderHonesty({
          itemCount: itemCountRaw,
          total: totalRaw,
          status: statusRaw,
          maxActiveUnitPrice,
        });
      } catch (e) {
        throw new BadRequestException(
          e instanceof Error ? e.message : 'Invalid shop order',
        );
      }
      const priorStatus = String(cur.status ?? 'new');
      const { needsStockDebit, needsStockRestock } =
        assertShopRevenueTransitionAllowed({
          nextStatus: honest.status,
          priorStatus,
        });
      // Restock against the prior order quantity (cancel must reverse the debit).
      const restockUnits = Number(cur.itemCount ?? honest.itemCount);
      return this.dataSource.transaction(async (manager) => {
        if (needsStockDebit) {
          await this.debitActiveStockForOrder(
            manager,
            shopId,
            honest.itemCount,
          );
        }
        if (needsStockRestock) {
          await this.creditActiveStockForOrder(
            manager,
            shopId,
            restockUnits,
          );
        }
        const rows = await manager.query(
          `
          UPDATE shop_orders SET customer_name = $2, item_count = $3, total = $4, status = $5
          WHERE id = $1::uuid AND shop_id = $6::uuid
          RETURNING id, shop_id AS "shopId", customer_name AS "customerName", item_count AS "itemCount",
            total::float8 AS total, status, created_at AS "createdAt"
          `,
          [
            id,
            customerName,
            honest.itemCount,
            honest.total,
            honest.status,
            shopId,
          ],
        );
        if (!rows.length) throw new NotFoundException('Order not found');
        return rows[0];
      });
    }
    const customerName = String(body.customerName ?? '').trim();
    if (!customerName) throw new BadRequestException('customerName required');
    let honest: { itemCount: number; total: number; status: string };
    try {
      honest = assertShopOrderHonesty({
        itemCount: Number(body.itemCount ?? 1),
        total: Number(body.total ?? 0),
        status: String(body.status ?? 'new'),
        maxActiveUnitPrice,
      });
    } catch (e) {
      throw new BadRequestException(
        e instanceof Error ? e.message : 'Invalid shop order',
      );
    }
    const { needsStockDebit } = assertShopRevenueTransitionAllowed({
      nextStatus: honest.status,
      priorStatus: null,
    });
    return this.dataSource.transaction(async (manager) => {
      if (needsStockDebit) {
        await this.debitActiveStockForOrder(
          manager,
          shopId,
          honest.itemCount,
        );
      }
      const rows = await manager.query(
        `
        INSERT INTO shop_orders (shop_id, customer_name, item_count, total, status)
        VALUES ($1::uuid, $2, $3, $4, $5)
        RETURNING id, shop_id AS "shopId", customer_name AS "customerName", item_count AS "itemCount",
          total::float8 AS total, status, created_at AS "createdAt"
        `,
        [shopId, customerName, honest.itemCount, honest.total, honest.status],
      );
      return rows[0];
    });
  }

  /**
   * Credit cancelled-sale units back onto the highest-stock active SKU
   * (symmetric to debitActiveStockForOrder).
   */
  private async creditActiveStockForOrder(
    manager: { query: (sql: string, params?: unknown[]) => Promise<any> },
    shopId: string,
    units: number,
  ): Promise<void> {
    const need = Math.max(0, Math.floor(Number(units) || 0));
    if (need < 1) return;
    const products = await manager.query(
      `
      SELECT id
      FROM shop_products
      WHERE shop_id = $1::uuid
        AND LOWER(TRIM(status)) = 'active'
      ORDER BY stock DESC, price DESC, id
      FOR UPDATE
      LIMIT 1
      `,
      [shopId],
    );
    if (!Array.isArray(products) || products.length === 0) {
      // Catalog may have been emptied after the sale — nothing to restock onto.
      return;
    }
    await manager.query(
      `
      UPDATE shop_products
      SET stock = stock + $2::int, updated_at = NOW()
      WHERE id = $1::uuid AND shop_id = $3::uuid
      `,
      [products[0].id, need, shopId],
    );
  }

  /**
   * Debit `units` from active catalog stock (FOR UPDATE). Blocks inventing
   * paid/shipped/completed GMV beyond on-hand inventory.
   */
  private async debitActiveStockForOrder(
    manager: { query: (sql: string, params?: unknown[]) => Promise<any> },
    shopId: string,
    units: number,
  ): Promise<void> {
    const need = Math.max(0, Math.floor(Number(units) || 0));
    if (need < 1) {
      throw new BadRequestException('itemCount required to record a paid sale');
    }
    const products = await manager.query(
      `
      SELECT id, stock::int AS stock
      FROM shop_products
      WHERE shop_id = $1::uuid
        AND LOWER(TRIM(status)) = 'active'
      ORDER BY stock DESC, price DESC, id
      FOR UPDATE
      `,
      [shopId],
    );
    const available = (products as { id: string; stock: number }[]).reduce(
      (sum, p) => sum + Math.max(0, Number(p.stock) || 0),
      0,
    );
    if (available < need) {
      throw new BadRequestException(
        `Insufficient active stock to record sale (need ${need}, have ${available})`,
      );
    }
    let remaining = need;
    for (const p of products as { id: string; stock: number }[]) {
      if (remaining <= 0) break;
      const have = Math.max(0, Number(p.stock) || 0);
      if (have <= 0) continue;
      const take = Math.min(have, remaining);
      const debited = await manager.query(
        `
        UPDATE shop_products
        SET stock = stock - $2::int, updated_at = NOW()
        WHERE id = $1::uuid AND shop_id = $3::uuid AND stock >= $2::int
        RETURNING id
        `,
        [p.id, take, shopId],
      );
      if (!Array.isArray(debited) || debited.length === 0) {
        throw new BadRequestException(
          'Could not debit stock for paid sale; refresh catalog and retry',
        );
      }
      remaining -= take;
    }
    if (remaining > 0) {
      throw new BadRequestException(
        'Could not debit stock for paid sale; refresh catalog and retry',
      );
    }
  }

  /** Highest active SKU price for honesty caps; null when catalog empty. */
  private async maxActiveProductPrice(shopId: string): Promise<number | null> {
    const rows = await this.dataSource.query(
      `
      SELECT MAX(price)::float8 AS max_price
      FROM shop_products
      WHERE shop_id = $1::uuid
        AND LOWER(TRIM(status)) = 'active'
      `,
      [shopId],
    );
    const max = rows[0]?.max_price;
    if (max == null || !Number.isFinite(Number(max))) return null;
    return Number(max);
  }
}
