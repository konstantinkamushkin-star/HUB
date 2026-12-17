/**
 * Canonicalize JSON-ish pricing payloads so key-order / nesting differences
 * do not falsely look like catalog mutations.
 */
export function canonicalizePricingPayload(value: unknown): unknown {
  if (Array.isArray(value)) {
    return value.map((v) => canonicalizePricingPayload(v));
  }
  if (value && typeof value === 'object') {
    const obj = value as Record<string, unknown>;
    const out: Record<string, unknown> = {};
    for (const k of Object.keys(obj).sort()) {
      out[k] = canonicalizePricingPayload(obj[k]);
    }
    return out;
  }
  return value;
}

export function pricingPayloadEqual(a: unknown, b: unknown): boolean {
  return (
    JSON.stringify(canonicalizePricingPayload(a)) ===
    JSON.stringify(canonicalizePricingPayload(b))
  );
}

/** True when the update would change catalog prices or additional expenses. */
export function tripPricingFieldsChanged(input: {
  dtoAdditionalExpenses: unknown | undefined;
  dtoPriceDetails: unknown | undefined | null;
  currentAdditionalExpenses: unknown;
  currentPriceDetails: unknown;
}): boolean {
  const {
    dtoAdditionalExpenses,
    dtoPriceDetails,
    currentAdditionalExpenses,
    currentPriceDetails,
  } = input;
  if (dtoAdditionalExpenses !== undefined) {
    const next = Array.isArray(dtoAdditionalExpenses)
      ? dtoAdditionalExpenses
      : [];
    const cur = Array.isArray(currentAdditionalExpenses)
      ? currentAdditionalExpenses
      : [];
    if (!pricingPayloadEqual(next, cur)) return true;
  }
  if (dtoPriceDetails !== undefined && dtoPriceDetails !== null) {
    const cur =
      currentPriceDetails &&
      typeof currentPriceDetails === 'object' &&
      !Array.isArray(currentPriceDetails)
        ? currentPriceDetails
        : { currency: 'USD' };
    if (!pricingPayloadEqual(dtoPriceDetails, cur)) return true;
  }
  return false;
}
