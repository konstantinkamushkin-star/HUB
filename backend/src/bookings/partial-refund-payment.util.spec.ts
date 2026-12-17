import { buildRefundPaymentAmounts } from './partial-refund-payment.util';

describe('buildRefundPaymentAmounts', () => {
  it('stores refunded total in refundAmount on partial (not charge total)', () => {
    const out = buildRefundPaymentAmounts({
      current: { status: 'paid', amount: 100 },
      chargeAmount: 5000,
      amountRefunded: 1500,
      fullyRefunded: false,
    });
    expect(out.refundAmount).toBe(1500);
    expect(out.amountRefunded).toBe(1500);
    expect(out.chargeAmount).toBe(5000);
  });

  it('on full refund prefers amount_refunded and keeps chargeAmount', () => {
    const out = buildRefundPaymentAmounts({
      current: {},
      chargeAmount: 5000,
      amountRefunded: 5000,
      fullyRefunded: true,
    });
    expect(out.refundAmount).toBe(5000);
    expect(out.amountRefunded).toBe(5000);
    expect(out.chargeAmount).toBe(5000);
  });

  it('does not invent refundAmount from charge total on ambiguous partial', () => {
    const out = buildRefundPaymentAmounts({
      current: { refundAmount: 200 },
      chargeAmount: 5000,
      amountRefunded: null,
      fullyRefunded: false,
    });
    expect(out.refundAmount).toBe(200);
    expect(out.chargeAmount).toBe(5000);
  });
});
