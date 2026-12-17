/**
 * Access JWT claim checks shared by HTTP JwtStrategy and chat WebSocket auth.
 * Access tokens must carry `typ: 'access'` + `jti` (minted since access+jti
 * rollout). Legacy typ-less / jti-less access JWTs are rejected — TTL is short
 * (15m), so no grace flag. `jti` is required so single-device logout can
 * denylist the exact token.
 */
export type JwtPurposePayload = {
  sub?: string;
  typ?: string;
  jti?: string;
  purpose?: string;
  iat?: number;
  exp?: number;
};

export function isAccessJwtPayload(
  payload: JwtPurposePayload | null | undefined,
): payload is JwtPurposePayload & {
  sub: string;
  typ: 'access';
  jti: string;
} {
  return (
    !!payload &&
    typeof payload.sub === 'string' &&
    payload.sub.length > 0 &&
    payload.purpose == null &&
    payload.typ === 'access' &&
    typeof payload.jti === 'string' &&
    payload.jti.length > 0
  );
}
