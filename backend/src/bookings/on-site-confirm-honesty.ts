/**
 * Pure honesty checks for on-site confirm/complete vs live catalog quote.
 * Currency spoof (same numeric amount, different currency) must not pass
 * without an explicit manual price + verification note.
 */
export type OnSiteConfirmHonestyInput = {
  liveAmount: number;
  liveCurrency: string;
  effectiveAmount: number;
  effectiveCurrency: string;
  hasManualPrice: boolean;
  hasNote: boolean;
};

export type OnSiteConfirmHonestyResult =
  | { ok: true }
  | { ok: false; message: string };

export function evaluateOnSiteConfirmHonesty(
  input: OnSiteConfirmHonestyInput,
): OnSiteConfirmHonestyResult {
  const liveCur = String(input.liveCurrency || 'USD').trim().toUpperCase();
  const effectiveCurrency = String(input.effectiveCurrency || 'USD')
    .trim()
    .toUpperCase();
  const liveCents = Math.round(Number(input.liveAmount) * 100);
  const effectiveCents = Math.round(Number(input.effectiveAmount) * 100);
  const amountMatches =
    Number.isFinite(input.effectiveAmount) && effectiveCents === liveCents;
  const currencyMatches = effectiveCurrency === liveCur;

  if (
    input.hasManualPrice &&
    Number.isFinite(input.effectiveAmount) &&
    effectiveCents < liveCents &&
    !input.hasNote
  ) {
    return {
      ok: false,
      message: `finalPriceAmount below live catalog quote requires manualVerificationNote (live=${Number(input.liveAmount).toFixed(2)} ${liveCur})`,
    };
  }

  // Same number, different currency (e.g. 100 USD → 100 RUB) is a settlement fraud vector.
  if (!currencyMatches) {
    if (!input.hasManualPrice || !input.hasNote) {
      return {
        ok: false,
        message:
          `On-site currency does not match live catalog: payment=${effectiveCurrency} live=${liveCur}` +
          (input.hasManualPrice
            ? '; currency override requires manualVerificationNote'
            : '; provide finalPriceAmount + manualVerificationNote'),
      };
    }
  }

  const matches = amountMatches && currencyMatches;
  if (!matches && !input.hasManualPrice) {
    return {
      ok: false,
      message: `On-site amount does not match live catalog: payment=${
        Number.isFinite(input.effectiveAmount)
          ? Number(input.effectiveAmount).toFixed(2)
          : 'n/a'
      } live=${Number(input.liveAmount).toFixed(2)} ${liveCur}; provide finalPriceAmount` +
        (input.hasNote
          ? ' (manualVerificationNote alone is not sufficient)'
          : ''),
    };
  }

  return { ok: true };
}
