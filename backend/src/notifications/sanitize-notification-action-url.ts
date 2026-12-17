/**
 * Inbox / push action URLs must stay in-app (`divehub://…`).
 * Drop http(s) and exotic schemes so a compromised or buggy writer cannot
 * phish via notification tap (iOS previously opened any scheme).
 */
export function sanitizeNotificationActionUrl(
  raw?: string | null,
): string | null {
  const t = String(raw ?? '')
    .trim()
    .slice(0, 2000);
  if (!t) return null;
  if (!/^divehub:\/\//i.test(t)) {
    return null;
  }
  // Reject embedded whitespace / control chars that break URL parsing.
  if (/[\u0000-\u001f\u007f]/.test(t)) {
    return null;
  }
  return t;
}
