import { BadRequestException, ConflictException } from '@nestjs/common';

/** Non-negative integer rev for `diverProfile.emergency` optimistic concurrency. */
export function readEmergencyRev(
  diverProfile: Record<string, unknown> | null | undefined,
): number {
  const v = diverProfile?.['emergencyRev'];
  if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
    return Math.floor(v);
  }
  if (typeof v === 'string' && /^\d+$/.test(v.trim())) {
    return parseInt(v.trim(), 10);
  }
  return 0;
}

/**
 * When PATCH includes `emergency`, require `expectedEmergencyRev` matching the
 * server rev (missing expected allowed only while server rev is 0).
 * On success bump rev + `emergencyUpdatedAt`. Throws ConflictException (409) when stale.
 */
export function applyEmergencyConcurrency(
  prev: Record<string, unknown>,
  patch: Record<string, unknown>,
  merged: Record<string, unknown>,
): Record<string, unknown> {
  if (!Object.prototype.hasOwnProperty.call(patch, 'emergency')) {
    return merged;
  }
  const currentRev = readEmergencyRev(prev);
  const expectedRaw = patch['expectedEmergencyRev'];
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
      'expectedEmergencyRev must be a non-negative integer',
    );
  }
  if (expected === null) {
    if (currentRev !== 0) {
      throw new ConflictException({
        statusCode: 409,
        message:
          'emergency contact is stale; reload profile and retry with expectedEmergencyRev',
        code: 'EMERGENCY_STALE',
        emergencyRev: currentRev,
        emergencyUpdatedAt: prev['emergencyUpdatedAt'] ?? null,
      });
    }
    expected = 0;
  }
  if (expected !== currentRev) {
    throw new ConflictException({
      statusCode: 409,
      message:
        'emergency contact is stale; reload profile and retry with expectedEmergencyRev',
      code: 'EMERGENCY_STALE',
      emergencyRev: currentRev,
      emergencyUpdatedAt: prev['emergencyUpdatedAt'] ?? null,
    });
  }
  const next: Record<string, unknown> = { ...merged };
  next['emergencyRev'] = currentRev + 1;
  next['emergencyUpdatedAt'] = new Date().toISOString();
  delete next['expectedEmergencyRev'];
  return next;
}
