import { evaluateOnSiteConfirmHonesty } from './on-site-confirm-honesty';

describe('evaluateOnSiteConfirmHonesty', () => {
  const base = {
    liveAmount: 100,
    liveCurrency: 'USD',
    effectiveAmount: 100,
    effectiveCurrency: 'USD',
    hasManualPrice: false,
    hasNote: false,
  };

  it('allows exact amount + currency match', () => {
    expect(evaluateOnSiteConfirmHonesty(base)).toEqual({ ok: true });
  });

  it('rejects same amount in a different currency without manual note', () => {
    const r = evaluateOnSiteConfirmHonesty({
      ...base,
      hasManualPrice: true,
      effectiveCurrency: 'RUB',
      hasNote: false,
    });
    expect(r.ok).toBe(false);
    if (r.ok === false) {
      expect(r.message).toMatch(/currency does not match/i);
    }
  });

  it('allows currency override only with manual price + note', () => {
    expect(
      evaluateOnSiteConfirmHonesty({
        ...base,
        hasManualPrice: true,
        effectiveCurrency: 'RUB',
        hasNote: true,
      }),
    ).toEqual({ ok: true });
  });

  it('rejects underquote without note', () => {
    const r = evaluateOnSiteConfirmHonesty({
      ...base,
      hasManualPrice: true,
      effectiveAmount: 50,
      hasNote: false,
    });
    expect(r.ok).toBe(false);
    if (r.ok === false) {
      expect(r.message).toMatch(/below live catalog/i);
    }
  });

  it('rejects mismatch without manual price', () => {
    const r = evaluateOnSiteConfirmHonesty({
      ...base,
      effectiveAmount: 80,
    });
    expect(r.ok).toBe(false);
    if (r.ok === false) {
      expect(r.message).toMatch(/does not match live catalog/i);
    }
  });
});
