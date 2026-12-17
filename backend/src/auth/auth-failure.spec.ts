import { BadRequestException, UnauthorizedException } from '@nestjs/common';
import {
  fallbackAuthFailureReason,
  mapValidationReason,
  matchAuthFailureAction,
  resolveAuthFailureReason,
  withAuthFailureReason,
} from './auth-failure';

describe('auth-failure', () => {
  describe('matchAuthFailureAction', () => {
    it('maps login and register paths with and without prefix', () => {
      expect(matchAuthFailureAction('/api/auth/login')).toBe('login');
      expect(matchAuthFailureAction('/auth/register?x=1')).toBe('register');
      expect(matchAuthFailureAction('/api/auth/apple/')).toBe('apple');
      expect(matchAuthFailureAction('/api/auth/google')).toBe('google');
      expect(matchAuthFailureAction('/api/auth/admin/login')).toBe('admin_login');
      expect(matchAuthFailureAction('/api/auth/admin/2fa/verify')).toBe(
        'admin_2fa',
      );
    });

    it('ignores unrelated auth routes', () => {
      expect(matchAuthFailureAction('/api/auth/me')).toBeNull();
      expect(matchAuthFailureAction('/api/auth/refresh')).toBeNull();
      expect(matchAuthFailureAction(undefined)).toBeNull();
    });
  });

  describe('mapValidationReason', () => {
    it('maps class-validator messages to stable reason keys', () => {
      expect(mapValidationReason(['email must be an email'])).toBe(
        'invalid_email',
      );
      expect(
        mapValidationReason([
          'password must be longer than or equal to 8 characters',
        ]),
      ).toBe('password_too_short');
      expect(
        mapValidationReason(['Personal data processing consent is required']),
      ).toBe('consent_required');
      expect(mapValidationReason(['Invalid phone number format'])).toBe(
        'invalid_phone',
      );
      expect(mapValidationReason(['property foo should not exist'])).toBe(
        'unexpected_fields',
      );
    });
  });

  describe('resolveAuthFailureReason', () => {
    it('prefers tagged reason over generic status', () => {
      const err = withAuthFailureReason(
        new UnauthorizedException('Invalid email or password'),
        'user_not_found',
      );
      expect(resolveAuthFailureReason(err)).toBe('user_not_found');
    });

    it('maps validation payload arrays', () => {
      const err = new BadRequestException(['email must be an email']);
      expect(resolveAuthFailureReason(err)).toBe('invalid_email');
    });

    it('falls back by status', () => {
      expect(fallbackAuthFailureReason(new UnauthorizedException())).toBe(
        'unauthorized',
      );
    });
  });
});
