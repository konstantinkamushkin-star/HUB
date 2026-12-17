import { withFreshMediaSignature } from './media-signed-url.util';

const MAX_DEPTH = 24;

/**
 * Recursively re-sign any string that points at `/api/media/private/…`
 * or `/api/media/files/…` (public feed/explore, longer TTL).
 * Catches avatarUrl / photoURL / cardImageUrl / photos[] / nested DTOs without
 * per-service wiring. Non-media strings and non-JSON values are unchanged.
 */
export function signPrivateMediaInPayload(
  data: unknown,
  secret: string,
  depth = 0,
  seen?: WeakSet<object>,
): unknown {
  if (data == null || depth > MAX_DEPTH) {
    return data;
  }
  if (typeof data === 'string') {
    const next = withFreshMediaSignature(data, secret);
    return next ?? data;
  }
  if (typeof data !== 'object') {
    return data;
  }
  if (data instanceof Date || Buffer.isBuffer(data)) {
    return data;
  }
  // Streams / special Nest types — leave alone.
  if (typeof (data as { pipe?: unknown }).pipe === 'function') {
    return data;
  }

  const tracker = seen ?? new WeakSet<object>();
  if (tracker.has(data as object)) {
    return data;
  }
  tracker.add(data as object);

  if (Array.isArray(data)) {
    let changed = false;
    const out = data.map((item) => {
      const next = signPrivateMediaInPayload(item, secret, depth + 1, tracker);
      if (next !== item) changed = true;
      return next;
    });
    return changed ? out : data;
  }

  const proto = Object.getPrototypeOf(data);
  // Only walk plain objects / null-prototype maps (API DTOs). Skip class
  // instances with methods (e.g. TypeORM entities still attached to manager).
  if (proto !== Object.prototype && proto !== null) {
    // Still walk enumerable own props into a plain copy — Nest JSON would too.
    const src = data as Record<string, unknown>;
    const keys = Object.keys(src);
    if (keys.length === 0) {
      return data;
    }
    let changed = false;
    const out: Record<string, unknown> = {};
    for (const key of keys) {
      const prev = src[key];
      const next = signPrivateMediaInPayload(prev, secret, depth + 1, tracker);
      out[key] = next;
      if (next !== prev) changed = true;
    }
    return changed ? out : data;
  }

  const src = data as Record<string, unknown>;
  let changed = false;
  const out: Record<string, unknown> = {};
  for (const key of Object.keys(src)) {
    const prev = src[key];
    const next = signPrivateMediaInPayload(prev, secret, depth + 1, tracker);
    out[key] = next;
    if (next !== prev) changed = true;
  }
  return changed ? out : data;
}
