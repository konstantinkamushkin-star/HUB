const ALLOWED_ORDER_STATUSES = new Set([
  'new',
  'paid',
  'shipped',
  'completed',
  'cancelled',
]);

/** Statuses that count as realized revenue / fulfillment in KPI screens. */
export const SHOP_REVENUE_STATUSES = new Set([
  'paid',
  'shipped',
  'completed',
]);

const MAX_ITEM_COUNT = 9999;

/**
 * Constrain owner-entered shop_orders totals against the live catalog so KPI
 * screens cannot invent unbounded revenue without products.
 *
 * - No active products → only total 0
 * - With products → total ≤ max(active unit price) × itemCount (2dp)
 * - Entering paid/shipped/completed is refused unless caller debits stock
 *   (see {@link assertShopRevenueTransitionAllowed})
 */
export function assertShopOrderHonesty(input: {
  itemCount: number;
  total: number;
  status: string;
  /** Max price among active catalog SKUs; null when catalog empty. */
  maxActiveUnitPrice: number | null;
}): { itemCount: number; total: number; status: string } {
  const itemCount = Number(input.itemCount);
  if (!Number.isInteger(itemCount) || itemCount < 1 || itemCount > MAX_ITEM_COUNT) {
    throw new Error(
      `itemCount must be an integer from 1 to ${MAX_ITEM_COUNT}`,
    );
  }
  const status = String(input.status ?? 'new').trim().toLowerCase() || 'new';
  if (!ALLOWED_ORDER_STATUSES.has(status)) {
    throw new Error(
      'status must be one of: new, paid, shipped, completed, cancelled',
    );
  }
  const rawTotal = Number(input.total);
  if (!Number.isFinite(rawTotal) || rawTotal < 0) {
    throw new Error('total must be a non-negative number');
  }
  const total = Math.round(rawTotal * 100) / 100;

  if (input.maxActiveUnitPrice == null) {
    if (total > 0) {
      throw new Error(
        'total must be 0 when the shop has no active catalog products',
      );
    }
    return { itemCount, total: 0, status };
  }

  const maxUnit = Number(input.maxActiveUnitPrice);
  if (!Number.isFinite(maxUnit) || maxUnit < 0) {
    throw new Error('catalog max unit price is invalid');
  }
  const maxTotal = Math.round(maxUnit * itemCount * 100) / 100;
  if (total > maxTotal + 0.001) {
    throw new Error(
      `total ${total} exceeds catalog max ${maxTotal} for ${itemCount} item(s)`,
    );
  }
  return { itemCount, total, status };
}

/**
 * Revenue statuses require a stock debit so owners cannot mint paid GMV from
 * empty shelves. Already-revenue rows may stay/move within the revenue set
 * without a second debit. Leaving revenue for `cancelled` requires a restock.
 */
export function assertShopRevenueTransitionAllowed(input: {
  nextStatus: string;
  priorStatus?: string | null;
}): { needsStockDebit: boolean; needsStockRestock: boolean } {
  const next = String(input.nextStatus ?? '')
    .trim()
    .toLowerCase();
  const prior = String(input.priorStatus ?? '')
    .trim()
    .toLowerCase();
  const priorWasRevenue = Boolean(prior && SHOP_REVENUE_STATUSES.has(prior));
  const nextIsRevenue = SHOP_REVENUE_STATUSES.has(next);
  const needsStockRestock =
    priorWasRevenue && next === 'cancelled' && !nextIsRevenue;
  if (!nextIsRevenue) {
    return { needsStockDebit: false, needsStockRestock };
  }
  if (priorWasRevenue) {
    return { needsStockDebit: false, needsStockRestock: false };
  }
  return { needsStockDebit: true, needsStockRestock: false };
}
