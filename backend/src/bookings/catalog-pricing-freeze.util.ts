/**
 * Shared helpers: freeze live catalog money fields while non-terminal bookings
 * still reference the course/service (on-site confirm re-quotes live catalog).
 */

export function moneyNumberEqual(
  a: unknown,
  b: unknown,
  eps = 1e-6,
): boolean {
  const na =
    a === null || a === undefined || a === ''
      ? null
      : Number(a);
  const nb =
    b === null || b === undefined || b === ''
      ? null
      : Number(b);
  if (na === null && nb === null) return true;
  if (na === null || nb === null) return false;
  if (!Number.isFinite(na) || !Number.isFinite(nb)) return false;
  return Math.abs(na - nb) <= eps;
}

export function moneyStringEqual(a: unknown, b: unknown): boolean {
  const sa = String(a ?? '')
    .trim()
    .toUpperCase();
  const sb = String(b ?? '')
    .trim()
    .toUpperCase();
  return sa === sb;
}
