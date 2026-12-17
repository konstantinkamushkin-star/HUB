import { extractPublicMediaName } from '../media/media-signed-url.util';

/** Strip query/hash so signed private-media URLs persist as canonical paths. */
export function normalizeStoredMediaUrl(url: string): string {
  const trimmed = (url ?? '').trim();
  if (!trimmed) {
    return trimmed;
  }
  if (trimmed.startsWith('http://') || trimmed.startsWith('https://')) {
    try {
      return new URL(trimmed).pathname;
    } catch {
      return trimmed.split(/[?#]/)[0];
    }
  }
  const pathOnly = trimmed.split(/[?#]/)[0];
  return pathOnly.startsWith('/') ? pathOnly : `/${pathOnly}`;
}

export function normalizeStoredMediaUrls(urls?: string[] | null): string[] {
  return (urls ?? []).map(normalizeStoredMediaUrl).filter((u) => u.length > 0);
}

/**
 * Dive-log / feed attachments must be public media only.
 * Rejects private user-media (avatars, cert cards, chat) so soft-delete cannot
 * unlink another user's private files and so the global private-media signer
 * cannot redistribute cert/chat bytes via published logs.
 */
export function filterPublicMediaUrls(urls?: string[] | null): string[] {
  const out: string[] = [];
  const seen = new Set<string>();
  for (const raw of normalizeStoredMediaUrls(urls)) {
    const name = extractPublicMediaName(raw);
    if (!name) continue;
    const canonical = `/api/media/files/${name}`;
    const key = name.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(canonical);
  }
  return out;
}
