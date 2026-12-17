import { BadRequestException, ConflictException } from '@nestjs/common';
import {
  applyEmergencyConcurrency,
  readEmergencyRev,
} from './emergency-concurrency';

describe('emergency concurrency', () => {
  it('readEmergencyRev defaults to 0', () => {
    expect(readEmergencyRev(null)).toBe(0);
    expect(readEmergencyRev({})).toBe(0);
    expect(readEmergencyRev({ emergencyRev: 3 })).toBe(3);
  });

  it('ignores patches that do not touch emergency', () => {
    const prev = { emergencyRev: 2 };
    const patch = { city: 'Eilat' };
    const merged = { ...prev, city: 'Eilat' };
    expect(applyEmergencyConcurrency(prev, patch, merged)).toEqual(merged);
  });

  it('bumps rev when expected matches', () => {
    const prev = { emergencyRev: 1, emergency: { emergencyContactName: 'A' } };
    const patch = {
      emergency: { emergencyContactName: 'B' },
      expectedEmergencyRev: 1,
    };
    const merged = { emergency: { emergencyContactName: 'B' } };
    const next = applyEmergencyConcurrency(prev, patch, merged);
    expect(next.emergencyRev).toBe(2);
    expect(typeof next.emergencyUpdatedAt).toBe('string');
    expect(next.expectedEmergencyRev).toBeUndefined();
  });

  it('allows missing expected only when server rev is 0', () => {
    const prev = {};
    const patch = { emergency: { emergencyContactPhone: '+1' } };
    const next = applyEmergencyConcurrency(prev, patch, {
      emergency: { emergencyContactPhone: '+1' },
    });
    expect(next.emergencyRev).toBe(1);
  });

  it('409 when expected missing and server rev > 0', () => {
    expect(() =>
      applyEmergencyConcurrency(
        { emergencyRev: 2 },
        { emergency: {} },
        { emergency: {} },
      ),
    ).toThrow(ConflictException);
  });

  it('409 when expected does not match', () => {
    expect(() =>
      applyEmergencyConcurrency(
        { emergencyRev: 4 },
        { emergency: {}, expectedEmergencyRev: 3 },
        { emergency: {} },
      ),
    ).toThrow(ConflictException);
  });

  it('400 on invalid expected', () => {
    expect(() =>
      applyEmergencyConcurrency(
        {},
        { emergency: {}, expectedEmergencyRev: -1 },
        { emergency: {} },
      ),
    ).toThrow(BadRequestException);
  });
});
