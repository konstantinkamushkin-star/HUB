import {
  assertShopOrderHonesty,
  assertShopRevenueTransitionAllowed,
} from './shop-order-honesty.util';

describe('assertShopOrderHonesty', () => {
  it('refuses fabricated totals when catalog is empty', () => {
    expect(() =>
      assertShopOrderHonesty({
        itemCount: 1,
        total: 9999,
        status: 'new',
        maxActiveUnitPrice: null,
      }),
    ).toThrow(/no active catalog/);
  });

  it('caps total to max unit price × itemCount', () => {
    expect(() =>
      assertShopOrderHonesty({
        itemCount: 2,
        total: 250,
        status: 'paid',
        maxActiveUnitPrice: 100,
      }),
    ).toThrow(/exceeds catalog max/);

    expect(
      assertShopOrderHonesty({
        itemCount: 2,
        total: 199.99,
        status: 'paid',
        maxActiveUnitPrice: 100,
      }),
    ).toEqual({ itemCount: 2, total: 199.99, status: 'paid' });
  });

  it('normalizes status and rejects unknown ones', () => {
    expect(
      assertShopOrderHonesty({
        itemCount: 1,
        total: 0,
        status: 'NEW',
        maxActiveUnitPrice: 50,
      }).status,
    ).toBe('new');

    expect(() =>
      assertShopOrderHonesty({
        itemCount: 1,
        total: 0,
        status: 'bogus',
        maxActiveUnitPrice: 50,
      }),
    ).toThrow(/status must be/);
  });
});

describe('assertShopRevenueTransitionAllowed', () => {
  it('requires stock debit when entering paid from new/create', () => {
    expect(
      assertShopRevenueTransitionAllowed({
        nextStatus: 'paid',
        priorStatus: null,
      }),
    ).toEqual({ needsStockDebit: true, needsStockRestock: false });
    expect(
      assertShopRevenueTransitionAllowed({
        nextStatus: 'paid',
        priorStatus: 'new',
      }),
    ).toEqual({ needsStockDebit: true, needsStockRestock: false });
  });

  it('does not re-debit within revenue statuses', () => {
    expect(
      assertShopRevenueTransitionAllowed({
        nextStatus: 'shipped',
        priorStatus: 'paid',
      }),
    ).toEqual({ needsStockDebit: false, needsStockRestock: false });
  });

  it('skips debit for non-revenue statuses', () => {
    expect(
      assertShopRevenueTransitionAllowed({
        nextStatus: 'cancelled',
        priorStatus: 'new',
      }),
    ).toEqual({ needsStockDebit: false, needsStockRestock: false });
  });

  it('restocks when cancelling a previously paid order', () => {
    expect(
      assertShopRevenueTransitionAllowed({
        nextStatus: 'cancelled',
        priorStatus: 'paid',
      }),
    ).toEqual({ needsStockDebit: false, needsStockRestock: true });
  });
});
