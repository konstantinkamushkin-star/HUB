import {
  pricingPayloadEqual,
  tripPricingFieldsChanged,
} from './trip-pricing-freeze.util';

describe('trip pricing freeze', () => {
  it('treats key-order-only priceDetails as equal', () => {
    expect(
      pricingPayloadEqual(
        { currency: 'USD', diving: { single: 100 } },
        { diving: { single: 100 }, currency: 'USD' },
      ),
    ).toBe(true);
  });

  it('detects expense / price mutations', () => {
    expect(
      tripPricingFieldsChanged({
        dtoAdditionalExpenses: [{ name: 'Park fee', amount: 20 }],
        dtoPriceDetails: undefined,
        currentAdditionalExpenses: [],
        currentPriceDetails: { currency: 'USD' },
      }),
    ).toBe(true);

    expect(
      tripPricingFieldsChanged({
        dtoAdditionalExpenses: undefined,
        dtoPriceDetails: { currency: 'USD', diving: { single: 50 } },
        currentAdditionalExpenses: [],
        currentPriceDetails: { currency: 'USD', diving: { single: 100 } },
      }),
    ).toBe(true);
  });

  it('ignores omitted pricing fields (no false freeze)', () => {
    expect(
      tripPricingFieldsChanged({
        dtoAdditionalExpenses: undefined,
        dtoPriceDetails: undefined,
        currentAdditionalExpenses: [{ name: 'x', amount: 1 }],
        currentPriceDetails: { currency: 'EUR' },
      }),
    ).toBe(false);
  });
});
