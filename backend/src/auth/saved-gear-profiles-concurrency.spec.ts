import { BadRequestException, ConflictException } from '@nestjs/common';
import {
  applySavedGearProfilesConcurrency,
  readSavedGearProfilesRev,
} from './saved-gear-profiles-concurrency';

describe('savedGearProfiles concurrency', () => {
  it('readSavedGearProfilesRev defaults to 0', () => {
    expect(readSavedGearProfilesRev(null)).toBe(0);
    expect(readSavedGearProfilesRev({})).toBe(0);
    expect(readSavedGearProfilesRev({ savedGearProfilesRev: 3 })).toBe(3);
  });

  it('ignores patches that do not touch savedGearProfiles', () => {
    const prev = { savedGearProfilesRev: 2 };
    const patch = { city: 'Eilat' };
    const merged = { ...prev, city: 'Eilat' };
    expect(applySavedGearProfilesConcurrency(prev, patch, merged)).toEqual(
      merged,
    );
  });

  it('bumps rev when expected matches', () => {
    const prev = { savedGearProfilesRev: 1, savedGearProfiles: [] };
    const patch = {
      savedGearProfiles: [{ id: 'a' }],
      expectedSavedGearProfilesRev: 1,
    };
    const merged = { savedGearProfiles: [{ id: 'a' }] };
    const next = applySavedGearProfilesConcurrency(prev, patch, merged);
    expect(next.savedGearProfilesRev).toBe(2);
    expect(typeof next.savedGearProfilesUpdatedAt).toBe('string');
    expect(next.expectedSavedGearProfilesRev).toBeUndefined();
  });

  it('allows missing expected only when server rev is 0', () => {
    const prev = {};
    const patch = { savedGearProfiles: [] };
    const next = applySavedGearProfilesConcurrency(prev, patch, {
      savedGearProfiles: [],
    });
    expect(next.savedGearProfilesRev).toBe(1);
  });

  it('409 when expected missing and server rev > 0', () => {
    expect(() =>
      applySavedGearProfilesConcurrency(
        { savedGearProfilesRev: 2 },
        { savedGearProfiles: [] },
        { savedGearProfiles: [] },
      ),
    ).toThrow(ConflictException);
  });

  it('409 when expected does not match', () => {
    expect(() =>
      applySavedGearProfilesConcurrency(
        { savedGearProfilesRev: 4 },
        { savedGearProfiles: [], expectedSavedGearProfilesRev: 3 },
        { savedGearProfiles: [] },
      ),
    ).toThrow(ConflictException);
  });

  it('400 on invalid expected', () => {
    expect(() =>
      applySavedGearProfilesConcurrency(
        {},
        { savedGearProfiles: [], expectedSavedGearProfilesRev: -1 },
        { savedGearProfiles: [] },
      ),
    ).toThrow(BadRequestException);
  });
});
