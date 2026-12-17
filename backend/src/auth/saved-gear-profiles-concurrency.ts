import { BadRequestException, ConflictException } from '@nestjs/common';

/** Non-negative integer rev for `diverProfile.savedGearProfiles` optimistic concurrency. */
export function readSavedGearProfilesRev(
  diverProfile: Record<string, unknown> | null | undefined,
): number {
  const v = diverProfile?.['savedGearProfilesRev'];
  if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
    return Math.floor(v);
  }
  if (typeof v === 'string' && /^\d+$/.test(v.trim())) {
    return parseInt(v.trim(), 10);
  }
  return 0;
}

/**
 * When PATCH includes `savedGearProfiles`, require `expectedSavedGearProfilesRev`
 * matching the server rev (missing expected allowed only while server rev is 0).
 * On success bump rev + `savedGearProfilesUpdatedAt`. Throws ConflictException (409) when stale.
 */
export function applySavedGearProfilesConcurrency(
  prev: Record<string, unknown>,
  patch: Record<string, unknown>,
  merged: Record<string, unknown>,
): Record<string, unknown> {
  if (!Object.prototype.hasOwnProperty.call(patch, 'savedGearProfiles')) {
    return merged;
  }
  const currentRev = readSavedGearProfilesRev(prev);
  const expectedRaw = patch['expectedSavedGearProfilesRev'];
  let expected: number | null = null;
  if (expectedRaw === undefined || expectedRaw === null) {
    expected = null;
  } else if (
    typeof expectedRaw === 'number' &&
    Number.isFinite(expectedRaw) &&
    expectedRaw >= 0
  ) {
    expected = Math.floor(expectedRaw);
  } else if (
    typeof expectedRaw === 'string' &&
    /^\d+$/.test(expectedRaw.trim())
  ) {
    expected = parseInt(expectedRaw.trim(), 10);
  } else {
    throw new BadRequestException(
      'expectedSavedGearProfilesRev must be a non-negative integer',
    );
  }
  if (expected === null) {
    if (currentRev !== 0) {
      throw new ConflictException({
        statusCode: 409,
        message:
          'savedGearProfiles is stale; reload profile and retry with expectedSavedGearProfilesRev',
        code: 'SAVED_GEAR_PROFILES_STALE',
        savedGearProfilesRev: currentRev,
        savedGearProfilesUpdatedAt: prev['savedGearProfilesUpdatedAt'] ?? null,
      });
    }
    expected = 0;
  }
  if (expected !== currentRev) {
    throw new ConflictException({
      statusCode: 409,
      message:
        'savedGearProfiles is stale; reload profile and retry with expectedSavedGearProfilesRev',
      code: 'SAVED_GEAR_PROFILES_STALE',
      savedGearProfilesRev: currentRev,
      savedGearProfilesUpdatedAt: prev['savedGearProfilesUpdatedAt'] ?? null,
    });
  }
  const next: Record<string, unknown> = { ...merged };
  next['savedGearProfilesRev'] = currentRev + 1;
  next['savedGearProfilesUpdatedAt'] = new Date().toISOString();
  delete next['expectedSavedGearProfilesRev'];
  return next;
}
