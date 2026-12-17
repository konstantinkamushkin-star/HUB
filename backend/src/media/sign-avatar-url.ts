import { withFreshPrivateMediaSignature } from './media-signed-url.util';

/**
 * Re-sign private avatar paths on API payloads; public/preset URLs unchanged.
 * Explicitly strips `uid` so GET stays HMAC-only (friends' Coil / no owner JWT).
 * Certs and contribution drafts bind `uid` and require JWT owner match on GET.
 */
export function signAvatarUrlField(
  avatarUrl: string | null | undefined,
  secret: string,
): string | null | undefined {
  if (avatarUrl == null) return avatarUrl;
  const signed = withFreshPrivateMediaSignature(avatarUrl, secret, {
    ownerUserId: null,
  });
  return signed === null ? undefined : signed;
}

export function withSignedAvatar<T extends { avatarUrl?: string | null }>(
  obj: T,
  secret: string,
): T {
  const next = signAvatarUrlField(obj.avatarUrl, secret);
  if (next === obj.avatarUrl) return obj;
  return { ...obj, avatarUrl: next };
}
