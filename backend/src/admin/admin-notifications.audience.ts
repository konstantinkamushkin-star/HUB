import { BadRequestException } from '@nestjs/common';

/** Default hard cap when audience.take is omitted. */
export const DEFAULT_PUSH_RECIPIENT_CAP = 500;
/** Absolute ceiling even if audience.take is higher. */
export const MAX_PUSH_RECIPIENT_CAP = 2_000;

/** Max push campaigns per admin per rolling hour. */
export const CAMPAIGN_RATE_LIMIT_PER_ADMIN = 3;
/** Max push campaigns globally per rolling hour. */
export const CAMPAIGN_RATE_LIMIT_GLOBAL = 10;
export const CAMPAIGN_RATE_LIMIT_WINDOW_MS = 60 * 60 * 1000;

export type PushAudienceFilter = {
  userIds: string[];
  role: string | null;
  countryCode: string | null;
  take: number;
};

const UUID_RE =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

/**
 * Reject broadcast-all / empty audience. Require at least one explicit
 * selector (userIds, role, or countryCode). Cap recipient take.
 */
export function parseExplicitPushAudience(
  raw: Record<string, unknown> | null | undefined,
): PushAudienceFilter {
  if (raw == null || typeof raw !== 'object' || Array.isArray(raw)) {
    throw new BadRequestException(
      'audience is required for push campaigns (userIds, role, and/or countryCode)',
    );
  }
  if (raw.all === true || raw.broadcast === true) {
    throw new BadRequestException(
      'audience.all / audience.broadcast is not allowed; specify userIds, role, or countryCode',
    );
  }

  const userIdsRaw = raw.userIds;
  const userIds: string[] = [];
  if (Array.isArray(userIdsRaw)) {
    for (const id of userIdsRaw) {
      if (typeof id !== 'string') continue;
      const t = id.trim();
      if (UUID_RE.test(t) && !userIds.includes(t)) {
        userIds.push(t);
      }
    }
  }

  const role =
    typeof raw.role === 'string' && raw.role.trim()
      ? raw.role.trim().slice(0, 64)
      : null;
  const countryCode =
    typeof raw.countryCode === 'string' && raw.countryCode.trim()
      ? raw.countryCode.trim().toUpperCase().slice(0, 8)
      : null;

  if (userIds.length === 0 && !role && !countryCode) {
    throw new BadRequestException(
      'audience must include non-empty userIds, role, and/or countryCode',
    );
  }

  let take = DEFAULT_PUSH_RECIPIENT_CAP;
  if (raw.take !== undefined && raw.take !== null) {
    const n = Number(raw.take);
    if (!Number.isFinite(n) || n < 1) {
      throw new BadRequestException('audience.take must be a positive number');
    }
    take = Math.min(Math.floor(n), MAX_PUSH_RECIPIENT_CAP);
  }

  // Explicit userIds list: never exceed list size or cap.
  if (userIds.length > 0 && !role && !countryCode) {
    take = Math.min(take, userIds.length, MAX_PUSH_RECIPIENT_CAP);
  }

  return { userIds, role, countryCode, take };
}
