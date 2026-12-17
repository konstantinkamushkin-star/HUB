import { blurCoordinates, bucketDistanceKm, haversineKm } from './geo.util';

describe('geo.util', () => {
  describe('blurCoordinates', () => {
    it('is deterministic for the same subjectId + pepper', () => {
      const a = blurCoordinates(25.1, 55.2, {
        subjectId: 'user-1',
        pepper: 'secret',
      });
      const b = blurCoordinates(25.1, 55.2, {
        subjectId: 'user-1',
        pepper: 'secret',
      });
      expect(a).toEqual(b);
      expect(a.latitude).not.toBe(25.1);
      expect(a.longitude).not.toBe(55.2);
    });

    it('differs across subjects', () => {
      const a = blurCoordinates(25.1, 55.2, {
        subjectId: 'user-1',
        pepper: 'secret',
      });
      const b = blurCoordinates(25.1, 55.2, {
        subjectId: 'user-2',
        pepper: 'secret',
      });
      expect(a).not.toEqual(b);
    });

    it('stays within ~1km-scale offset', () => {
      const blurred = blurCoordinates(0, 0, {
        subjectId: 'user-1',
        pepper: 'secret',
      });
      const d = haversineKm(0, 0, blurred.latitude, blurred.longitude);
      expect(d).toBeLessThan(1.5);
      expect(d).toBeGreaterThan(0);
    });
  });

  describe('bucketDistanceKm', () => {
    it('rounds to 0.5 km by default', () => {
      expect(bucketDistanceKm(1.24)).toBe(1);
      expect(bucketDistanceKm(1.26)).toBe(1.5);
      expect(bucketDistanceKm(0.1)).toBe(0);
    });
  });
});
