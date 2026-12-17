/** Caps for public analytics ingest (PII sink + payload DoS). */
export const ANALYTICS_PROPERTIES_MAX_KEYS = 20;
export const ANALYTICS_PROPERTIES_MAX_KEY_LEN = 64;
export const ANALYTICS_PROPERTIES_MAX_STRING_LEN = 256;
export const ANALYTICS_PROPERTIES_MAX_JSON_BYTES = 4_096;

/**
 * Bound client `properties`: key count, key/value size, shallow values only.
 * Returns null when empty after scrubbing.
 */
export function sanitizeAnalyticsProperties(
  raw: unknown,
): Record<string, string | number | boolean | null> | null {
  if (raw == null || typeof raw !== 'object' || Array.isArray(raw)) {
    return null;
  }
  const src = raw as Record<string, unknown>;
  const out: Record<string, string | number | boolean | null> = {};
  let keys = 0;
  for (const key of Object.keys(src)) {
    if (keys >= ANALYTICS_PROPERTIES_MAX_KEYS) break;
    const k = key.trim().slice(0, ANALYTICS_PROPERTIES_MAX_KEY_LEN);
    if (!k) continue;
    const v = src[key];
    if (v == null) {
      out[k] = null;
    } else if (typeof v === 'boolean' || typeof v === 'number') {
      if (typeof v === 'number' && !Number.isFinite(v)) continue;
      out[k] = v;
    } else if (typeof v === 'string') {
      out[k] = v.slice(0, ANALYTICS_PROPERTIES_MAX_STRING_LEN);
    } else {
      // Drop nested objects/arrays — force clients to flatten.
      continue;
    }
    keys += 1;
  }
  if (keys === 0) return null;
  try {
    const json = JSON.stringify(out);
    if (json.length > ANALYTICS_PROPERTIES_MAX_JSON_BYTES) {
      return null;
    }
  } catch {
    return null;
  }
  return out;
}
