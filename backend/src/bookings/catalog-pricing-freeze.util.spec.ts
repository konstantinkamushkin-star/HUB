import {
  moneyNumberEqual,
  moneyStringEqual,
} from './catalog-pricing-freeze.util';

describe('catalog-pricing-freeze.util', () => {
  it('compares money numbers with null/empty tolerance', () => {
    expect(moneyNumberEqual(null, null)).toBe(true);
    expect(moneyNumberEqual('', null)).toBe(true);
    expect(moneyNumberEqual(10, 10)).toBe(true);
    expect(moneyNumberEqual(10, 10.0000001)).toBe(true);
    expect(moneyNumberEqual(10, 11)).toBe(false);
    expect(moneyNumberEqual(null, 0)).toBe(false);
  });

  it('compares currency strings case-insensitively', () => {
    expect(moneyStringEqual('usd', 'USD')).toBe(true);
    expect(moneyStringEqual('USD', 'EUR')).toBe(false);
  });
});
