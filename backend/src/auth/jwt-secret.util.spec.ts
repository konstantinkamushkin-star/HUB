import { ConfigService } from '@nestjs/config';
import { allowsJwtDevFallback, resolveJwtSecret } from './jwt-secret.util';

describe('jwt-secret.util', () => {
  describe('allowsJwtDevFallback', () => {
    it('only allows explicit development|local', () => {
      expect(allowsJwtDevFallback('development')).toBe(true);
      expect(allowsJwtDevFallback('local')).toBe(true);
      expect(allowsJwtDevFallback('production')).toBe(false);
      expect(allowsJwtDevFallback('staging')).toBe(false);
      expect(allowsJwtDevFallback(undefined)).toBe(false);
      expect(allowsJwtDevFallback('')).toBe(false);
    });
  });

  describe('resolveJwtSecret', () => {
    it('returns configured secret', () => {
      const cs = {
        get: (key: string) => (key === 'JWT_SECRET' ? ' real-secret ' : 'production'),
      } as ConfigService;
      expect(resolveJwtSecret(cs)).toBe('real-secret');
    });

    it('falls back only in development/local', () => {
      const cs = {
        get: (key: string) =>
          key === 'JWT_SECRET' ? undefined : 'development',
      } as ConfigService;
      expect(resolveJwtSecret(cs)).toBe('dev-only-secret-key');
    });

    it('throws when secret missing outside local/dev', () => {
      const cs = {
        get: (key: string) =>
          key === 'JWT_SECRET' ? '' : 'staging',
      } as ConfigService;
      expect(() => resolveJwtSecret(cs)).toThrow(/JWT_SECRET is required/);
    });
  });
});
