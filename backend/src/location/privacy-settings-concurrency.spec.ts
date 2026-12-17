import { BadRequestException, ConflictException } from '@nestjs/common';
import {
  assertPrivacySettingsConcurrency,
  readPrivacySettingsRev,
} from './privacy-settings-concurrency';

describe('privacy settings concurrency', () => {
  it('readPrivacySettingsRev defaults to 0', () => {
    expect(readPrivacySettingsRev(null)).toBe(0);
    expect(readPrivacySettingsRev({})).toBe(0);
    expect(readPrivacySettingsRev({ privacySettingsRev: 3 })).toBe(3);
  });

  it('bumps rev when expected matches', () => {
    expect(assertPrivacySettingsConcurrency(1, 1)).toBe(2);
  });

  it('allows missing expected only when server rev is 0', () => {
    expect(assertPrivacySettingsConcurrency(0, undefined)).toBe(1);
  });

  it('409 when expected missing and server rev > 0', () => {
    expect(() => assertPrivacySettingsConcurrency(2, undefined)).toThrow(
      ConflictException,
    );
  });

  it('409 when expected does not match', () => {
    expect(() => assertPrivacySettingsConcurrency(4, 3)).toThrow(
      ConflictException,
    );
  });

  it('400 on invalid expected', () => {
    expect(() => assertPrivacySettingsConcurrency(0, -1)).toThrow(
      BadRequestException,
    );
  });
});
