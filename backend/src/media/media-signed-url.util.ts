import { createHmac, timingSafeEqual } from 'crypto';

/** Default TTL for private media signed URLs (1 hour). */
export const PRIVATE_MEDIA_SIGN_TTL_SEC = 3600;

/**
 * Default TTL for public feed/explore media signed URLs (7 days).
 * Longer than private so Coil caches survive between feed refreshes;
 * still not indefinite UUID capability URLs.
 */
export const PUBLIC_MEDIA_SIGN_TTL_SEC = 7 * 24 * 3600;

const PRIVATE_MEDIA_URL_PREFIX = '/api/media/private/';
const PUBLIC_MEDIA_URL_PREFIX = '/api/media/files/';

const MEDIA_NAME_RE =
  /^[a-f0-9-]{36}\.(jpe?g|png|webp|pdf|mp4|mov|m4a)$/i;

const UUID_CONV =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

/**
 * Canonical private-media path (no query). Null if not a private media URL.
 */
export function extractPrivateMediaName(rawUrl: string): string | null {
  const raw = (rawUrl || '').trim();
  if (!raw) return null;
  let pathname = raw;
  try {
    if (/^https?:\/\//i.test(raw)) {
      pathname = new URL(raw).pathname || '';
    } else {
      pathname = raw.split(/[?#]/)[0];
    }
  } catch {
    return null;
  }
  const idx = pathname.indexOf(PRIVATE_MEDIA_URL_PREFIX);
  if (idx === -1) return null;
  const name = pathname
    .slice(idx + PRIVATE_MEDIA_URL_PREFIX.length)
    .split(/[?#]/)[0];
  if (!MEDIA_NAME_RE.test(name)) {
    return null;
  }
  return name;
}

/**
 * Canonical public-media filename from a relative or absolute URL.
 * Null if not under `/api/media/files/`.
 */
export function extractPublicMediaName(rawUrl: string): string | null {
  const raw = (rawUrl || '').trim();
  if (!raw) return null;
  let pathname = raw;
  try {
    if (/^https?:\/\//i.test(raw)) {
      pathname = new URL(raw).pathname || '';
    } else {
      pathname = raw.split(/[?#]/)[0];
    }
  } catch {
    return null;
  }
  const idx = pathname.indexOf(PUBLIC_MEDIA_URL_PREFIX);
  if (idx === -1) return null;
  const name = pathname
    .slice(idx + PUBLIC_MEDIA_URL_PREFIX.length)
    .split(/[?#]/)[0];
  if (!MEDIA_NAME_RE.test(name)) {
    return null;
  }
  return name;
}

export function publicMediaCanonicalPath(filename: string): string {
  return `${PUBLIC_MEDIA_URL_PREFIX}${filename}`;
}

/** Conversation id claim from a private media URL query (`cid=`), if present. */
export function extractPrivateMediaConversationId(
  rawUrl: string,
): string | null {
  const trimmed = String(rawUrl ?? '').trim();
  if (!trimmed) return null;
  try {
    const u = /^https?:\/\//i.test(trimmed)
      ? new URL(trimmed)
      : new URL(trimmed, 'http://local.invalid');
    const cid = u.searchParams.get('cid')?.trim() ?? '';
    return UUID_CONV.test(cid) ? cid : null;
  } catch {
    return null;
  }
}

/** Owner user id claim from a private media URL query (`uid=`), if present. */
export function extractPrivateMediaOwnerUserId(
  rawUrl: string,
): string | null {
  const trimmed = String(rawUrl ?? '').trim();
  if (!trimmed) return null;
  try {
    const u = /^https?:\/\//i.test(trimmed)
      ? new URL(trimmed)
      : new URL(trimmed, 'http://local.invalid');
    const uid = u.searchParams.get('uid')?.trim() ?? '';
    return UUID_CONV.test(uid) ? uid : null;
  } catch {
    return null;
  }
}

export function privateMediaCanonicalPath(filename: string): string {
  return `${PRIVATE_MEDIA_URL_PREFIX}${filename}`;
}

function signPayload(
  name: string,
  exp: number,
  secret: string,
  conversationId?: string | null,
  ownerUserId?: string | null,
): string {
  const cid =
    conversationId && UUID_CONV.test(conversationId) ? conversationId : '';
  const uid =
    ownerUserId && UUID_CONV.test(ownerUserId) ? ownerUserId : '';
  let body = `media-private:v1:${name}:${exp}`;
  if (cid) body += `:cid:${cid}`;
  if (uid) body += `:uid:${uid}`;
  return createHmac('sha256', secret).update(body, 'utf8').digest('base64url');
}

export type SignPrivateMediaOptions = {
  ttlSec?: number;
  /** When set, HMAC binds the URL to a chat conversation (ACL claim). */
  conversationId?: string | null;
  /**
   * When set, HMAC binds the URL to the uploading user. GET + resign of
   * uid-bound non-chat private URLs require a matching JWT (certs / drafts).
   * Avatars pass `ownerUserId: null` so Coil can load HMAC-only without owner JWT.
   */
  ownerUserId?: string | null;
};

/** Append short-lived HMAC query params to a canonical private media path. */
export function signPrivateMediaPath(
  filename: string,
  secret: string,
  ttlSecOrOpts: number | SignPrivateMediaOptions = PRIVATE_MEDIA_SIGN_TTL_SEC,
): string {
  const opts: SignPrivateMediaOptions =
    typeof ttlSecOrOpts === 'number'
      ? { ttlSec: ttlSecOrOpts }
      : ttlSecOrOpts ?? {};
  const ttlSec = opts.ttlSec ?? PRIVATE_MEDIA_SIGN_TTL_SEC;
  const cid =
    opts.conversationId && UUID_CONV.test(opts.conversationId)
      ? opts.conversationId
      : null;
  const uid =
    opts.ownerUserId && UUID_CONV.test(opts.ownerUserId)
      ? opts.ownerUserId
      : null;
  const exp = Math.floor(Date.now() / 1000) + Math.max(60, ttlSec);
  const sig = signPayload(filename, exp, secret, cid, uid);
  let url = `${privateMediaCanonicalPath(filename)}?exp=${exp}&sig=${encodeURIComponent(sig)}`;
  if (cid) {
    url += `&cid=${encodeURIComponent(cid)}`;
  }
  if (uid) {
    url += `&uid=${encodeURIComponent(uid)}`;
  }
  return url;
}

function signatureMatches(
  filename: string,
  exp: number,
  sigRaw: string | undefined,
  secret: string,
  conversationId?: string | null,
  ownerUserId?: string | null,
): boolean {
  if (!secret || !filename || !Number.isFinite(exp)) return false;
  const sig = String(sigRaw ?? '').trim();
  if (!sig) return false;
  const expected = signPayload(
    filename,
    exp,
    secret,
    conversationId,
    ownerUserId,
  );
  try {
    const a = Buffer.from(sig, 'utf8');
    const b = Buffer.from(expected, 'utf8');
    if (a.length !== b.length) return false;
    return timingSafeEqual(a, b);
  } catch {
    return false;
  }
}

export function verifyPrivateMediaSignature(
  filename: string,
  expRaw: string | undefined,
  sigRaw: string | undefined,
  secret: string,
  conversationId?: string | null,
  ownerUserId?: string | null,
): boolean {
  if (!secret || !filename) return false;
  const exp = parseInt(String(expRaw ?? ''), 10);
  if (!Number.isFinite(exp) || exp < Math.floor(Date.now() / 1000)) {
    return false;
  }
  return signatureMatches(
    filename,
    exp,
    sigRaw,
    secret,
    conversationId,
    ownerUserId,
  );
}

/**
 * True when `sig` matches `filename`+`exp`(+optional cid/uid) even if `exp` is in the past.
 * Used so Coil/clients that still hold an expired signed URL can refresh
 * without turning UUID knowledge alone into indefinite access.
 */
export function verifyPrivateMediaSignatureAllowExpired(
  filename: string,
  expRaw: string | undefined,
  sigRaw: string | undefined,
  secret: string,
  conversationId?: string | null,
  ownerUserId?: string | null,
): boolean {
  if (!secret || !filename) return false;
  const exp = parseInt(String(expRaw ?? ''), 10);
  if (!Number.isFinite(exp) || exp <= 0) return false;
  return signatureMatches(
    filename,
    exp,
    sigRaw,
    secret,
    conversationId,
    ownerUserId,
  );
}

/**
 * If `url` points at private media, return a freshly signed URL.
 * Public / unrelated URLs are returned unchanged (query stripped only for private).
 * Preserves `cid` / `uid` claims when present on the input URL or via opts.
 */
export function withFreshPrivateMediaSignature(
  url: string | null | undefined,
  secret: string,
  ttlSecOrOpts: number | SignPrivateMediaOptions = PRIVATE_MEDIA_SIGN_TTL_SEC,
): string | null {
  if (url == null) return null;
  const trimmed = String(url).trim();
  if (!trimmed) return null;
  const name = extractPrivateMediaName(trimmed);
  if (!name) return trimmed;
  const opts: SignPrivateMediaOptions =
    typeof ttlSecOrOpts === 'number'
      ? { ttlSec: ttlSecOrOpts }
      : { ...ttlSecOrOpts };
  if (!opts.conversationId) {
    opts.conversationId = extractPrivateMediaConversationId(trimmed);
  }
  if (opts.ownerUserId === undefined) {
    opts.ownerUserId = extractPrivateMediaOwnerUserId(trimmed);
  }
  return signPrivateMediaPath(name, secret, opts);
}

/**
 * Re-sign a private media URL only when the caller presents a previously valid
 * HMAC (including expired). Returns null when the URL is not private or the
 * prior signature is invalid/tampered. Preserves conversation `cid` / owner `uid`.
 */
export function refreshPrivateMediaSignature(
  rawUrl: string,
  secret: string,
  ttlSec: number = PRIVATE_MEDIA_SIGN_TTL_SEC,
): string | null {
  const trimmed = String(rawUrl ?? '').trim();
  if (!trimmed) return null;
  const name = extractPrivateMediaName(trimmed);
  if (!name) return null;
  let exp: string | undefined;
  let sig: string | undefined;
  let cid: string | null = null;
  let uid: string | null = null;
  try {
    const u = /^https?:\/\//i.test(trimmed)
      ? new URL(trimmed)
      : new URL(trimmed, 'http://local.invalid');
    exp = u.searchParams.get('exp') ?? undefined;
    sig = u.searchParams.get('sig') ?? undefined;
    const rawCid = u.searchParams.get('cid')?.trim() ?? '';
    cid = UUID_CONV.test(rawCid) ? rawCid : null;
    const rawUid = u.searchParams.get('uid')?.trim() ?? '';
    uid = UUID_CONV.test(rawUid) ? rawUid : null;
  } catch {
    return null;
  }
  if (
    !verifyPrivateMediaSignatureAllowExpired(
      name,
      exp,
      sig,
      secret,
      cid,
      uid,
    )
  ) {
    return null;
  }
  return signPrivateMediaPath(name, secret, {
    ttlSec,
    conversationId: cid,
    ownerUserId: uid,
  });
}

function signPublicPayload(name: string, exp: number, secret: string): string {
  return createHmac('sha256', secret)
    .update(`media-public:v1:${name}:${exp}`, 'utf8')
    .digest('base64url');
}

function publicSignatureMatches(
  filename: string,
  exp: number,
  sigRaw: string | undefined,
  secret: string,
): boolean {
  if (!secret || !filename || !Number.isFinite(exp)) return false;
  const sig = String(sigRaw ?? '').trim();
  if (!sig) return false;
  const expected = signPublicPayload(filename, exp, secret);
  try {
    const a = Buffer.from(sig, 'utf8');
    const b = Buffer.from(expected, 'utf8');
    if (a.length !== b.length) return false;
    return timingSafeEqual(a, b);
  } catch {
    return false;
  }
}

/** Append longer-lived HMAC query params to a canonical public media path. */
export function signPublicMediaPath(
  filename: string,
  secret: string,
  ttlSec: number = PUBLIC_MEDIA_SIGN_TTL_SEC,
): string {
  const exp = Math.floor(Date.now() / 1000) + Math.max(60, ttlSec);
  const sig = signPublicPayload(filename, exp, secret);
  return `${publicMediaCanonicalPath(filename)}?exp=${exp}&sig=${encodeURIComponent(sig)}`;
}

export function verifyPublicMediaSignature(
  filename: string,
  expRaw: string | undefined,
  sigRaw: string | undefined,
  secret: string,
): boolean {
  if (!secret || !filename) return false;
  const exp = parseInt(String(expRaw ?? ''), 10);
  if (!Number.isFinite(exp) || exp < Math.floor(Date.now() / 1000)) {
    return false;
  }
  return publicSignatureMatches(filename, exp, sigRaw, secret);
}

/**
 * True when `sig` matches even if `exp` is past (for soft migration / diagnostics).
 */
export function verifyPublicMediaSignatureAllowExpired(
  filename: string,
  expRaw: string | undefined,
  sigRaw: string | undefined,
  secret: string,
): boolean {
  if (!secret || !filename) return false;
  const exp = parseInt(String(expRaw ?? ''), 10);
  if (!Number.isFinite(exp) || exp <= 0) return false;
  return publicSignatureMatches(filename, exp, sigRaw, secret);
}

/**
 * If `url` points at public media, return a freshly signed URL.
 * Private / unrelated URLs are returned unchanged.
 */
export function withFreshPublicMediaSignature(
  url: string | null | undefined,
  secret: string,
  ttlSec: number = PUBLIC_MEDIA_SIGN_TTL_SEC,
): string | null {
  if (url == null) return null;
  const trimmed = String(url).trim();
  if (!trimmed) return null;
  const name = extractPublicMediaName(trimmed);
  if (!name) return trimmed;
  return signPublicMediaPath(name, secret, ttlSec);
}

/**
 * Re-sign a public media URL only when the caller presents a previously valid
 * HMAC (including expired). Returns null when the URL is not public or the
 * prior signature is invalid/tampered. Unsigned legacy UUID paths cannot resign
 * via this path (no prior proof).
 */
export function refreshPublicMediaSignature(
  rawUrl: string,
  secret: string,
  ttlSec: number = PUBLIC_MEDIA_SIGN_TTL_SEC,
): string | null {
  const trimmed = String(rawUrl ?? '').trim();
  if (!trimmed) return null;
  const name = extractPublicMediaName(trimmed);
  if (!name) return null;
  let exp: string | undefined;
  let sig: string | undefined;
  try {
    const u = /^https?:\/\//i.test(trimmed)
      ? new URL(trimmed)
      : new URL(trimmed, 'http://local.invalid');
    exp = u.searchParams.get('exp') ?? undefined;
    sig = u.searchParams.get('sig') ?? undefined;
  } catch {
    return null;
  }
  if (!verifyPublicMediaSignatureAllowExpired(name, exp, sig, secret)) {
    return null;
  }
  return signPublicMediaPath(name, secret, ttlSec);
}

/**
 * Re-sign private or public media URL strings for API responses.
 * Private wins when both prefixes somehow match; otherwise public; else unchanged.
 */
export function withFreshMediaSignature(
  url: string | null | undefined,
  secret: string,
): string | null {
  if (url == null) return null;
  const trimmed = String(url).trim();
  if (!trimmed) return null;
  if (extractPrivateMediaName(trimmed)) {
    return withFreshPrivateMediaSignature(trimmed, secret);
  }
  if (extractPublicMediaName(trimmed)) {
    return withFreshPublicMediaSignature(trimmed, secret);
  }
  return trimmed;
}
