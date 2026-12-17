/**
 * Build payment JSON fields for a Stripe charge.refunded (partial or full).
 * refundAmount / amountRefunded = cumulative refunded cents (not charge total).
 * chargeAmount = original Charge.amount when known.
 */
export function buildRefundPaymentAmounts(opts: {
  current: Record<string, unknown>;
  /** Charge.amount (smallest currency unit). */
  chargeAmount: number | null;
  /** Charge.amount_refunded (smallest currency unit). */
  amountRefunded: number | null;
  fullyRefunded: boolean;
}): {
  refundAmount: number | undefined;
  amountRefunded: number | undefined;
  chargeAmount: number | undefined;
} {
  const { current, chargeAmount, amountRefunded, fullyRefunded } = opts;
  const priorRefunded =
    typeof current.amountRefunded === 'number'
      ? current.amountRefunded
      : typeof current.refundAmount === 'number'
        ? current.refundAmount
        : undefined;
  const refundedTotal =
    amountRefunded !== null
      ? amountRefunded
      : fullyRefunded && chargeAmount !== null
        ? chargeAmount
        : priorRefunded;
  const priorCharge =
    typeof current.chargeAmount === 'number' &&
    Number.isFinite(current.chargeAmount)
      ? current.chargeAmount
      : undefined;
  return {
    refundAmount: refundedTotal,
    amountRefunded: refundedTotal,
    chargeAmount: chargeAmount !== null ? chargeAmount : priorCharge,
  };
}
