import {
  generatePasswordResetCode,
  hashPasswordResetCode,
  isPrivateRelayEmail,
  normalizePasswordResetCode,
  normalizePasswordResetEmail,
  passwordMeetsPolicy,
  passwordResetCodeMatches,
} from './auth-password.util';

describe('auth-password.util', () => {
  describe('normalizePasswordResetEmail', () => {
    it('trims and lowercases', () => {
      expect(normalizePasswordResetEmail('  User@Example.COM ')).toBe(
        'user@example.com',
      );
    });

    it('handles empty', () => {
      expect(normalizePasswordResetEmail('')).toBe('');
      expect(normalizePasswordResetEmail(null as unknown as string)).toBe('');
    });
  });

  describe('normalizePasswordResetCode', () => {
    it('strips spaces from emailed OTP styling', () => {
      expect(normalizePasswordResetCode('1 8 4 1 2 3')).toBe('184123');
      expect(normalizePasswordResetCode('184\u00a0123')).toBe('184123');
    });

    it('trims edges', () => {
      expect(normalizePasswordResetCode('  654321  ')).toBe('654321');
    });
  });

  describe('passwordMeetsPolicy', () => {
    it('accepts latin letter + digit, length >= 8', () => {
      expect(passwordMeetsPolicy('Az272854!')).toBe(true);
      expect(passwordMeetsPolicy('password1')).toBe(true);
    });

    it('rejects short, letters-only, digits-only, cyrillic-only letter+digit', () => {
      expect(passwordMeetsPolicy('Ab12')).toBe(false);
      expect(passwordMeetsPolicy('password')).toBe(false);
      expect(passwordMeetsPolicy('12345678')).toBe(false);
      // Policy requires Latin a-zA-Z (parity with iOS ForcePasswordChange).
      expect(passwordMeetsPolicy('Пароль123')).toBe(false);
    });
  });

  describe('isPrivateRelayEmail', () => {
    it('detects Apple Hide My Email', () => {
      expect(
        isPrivateRelayEmail('cb22qhzdrp@privaterelay.appleid.com'),
      ).toBe(true);
      expect(isPrivateRelayEmail('user@gmail.com')).toBe(false);
    });
  });

  describe('password reset code hashing', () => {
    const pepper = 'test-pepper';

    it('generatePasswordResetCode returns 6 digits', () => {
      const code = generatePasswordResetCode();
      expect(code).toMatch(/^\d{6}$/);
      expect(Number(code)).toBeGreaterThanOrEqual(100000);
      expect(Number(code)).toBeLessThanOrEqual(999999);
    });

    it('matches hashed code and rejects plaintext / wrong code', () => {
      const code = '184123';
      const hash = hashPasswordResetCode(code, pepper);
      expect(passwordResetCodeMatches(code, hash, pepper)).toBe(true);
      expect(passwordResetCodeMatches('1 8 4 1 2 3', hash, pepper)).toBe(true);
      expect(passwordResetCodeMatches('000000', hash, pepper)).toBe(false);
      expect(passwordResetCodeMatches(code, code, pepper)).toBe(false);
      expect(passwordResetCodeMatches(code, null, pepper)).toBe(false);
    });
  });
});
