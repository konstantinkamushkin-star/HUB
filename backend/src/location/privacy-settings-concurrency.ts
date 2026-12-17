import { BadRequestException, ConflictException } from '@nestjs/common';

/** Non-negative integer rev for user privacy column flags. */
export function readPrivacySettingsRev(
  user: { privacySettingsRev?: unknown } | null | undefined,
): number {
  const v = user?.privacySettingsRev;
  if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
    return Math.floor(v);
  }
  if (typeof v === 'string' && /^\d+$/.test(v.trim())) {
    return parseInt(v.trim(), 10);
  }
  return 0;
}

/**
 * Require `expectedPrivacySettingsRev` matching the server rev when any privacy
 * flag is written (missing expected allowed only while server rev is 0).
 * Returns the next rev to persist. Throws ConflictException (409) when stale.
 */
export function assertPrivacySettingsConcurrency(
  currentRev: number,
  expectedRaw: unknown,
): number {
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
      'expectedPrivacySettingsRev must be a non-negative integer',
    );
  }
  if (expected === null) {
    if (currentRev !== 0) {
      throw new ConflictException({
        statusCode: 409,
        message:
          'privacy settings are stale; reload profile and retry with expectedPrivacySettingsRev',
        code: 'PRIVACY_SETTINGS_STALE',
        privacySettingsRev: currentRev,
      });
    }
    expected = 0;
  }
  if (expected !== currentRev) {
    throw new ConflictException({
      statusCode: 409,
      message:
        'privacy settings are stale; reload profile and retry with expectedPrivacySettingsRev',
      code: 'PRIVACY_SETTINGS_STALE',
      privacySettingsRev: currentRev,
    });
  }
  return currentRev + 1;
}
