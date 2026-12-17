import { randomUUID } from 'crypto';
import type { User } from '../users/entities/user.entity';

/** Fields that must not be persisted outside Russia for a Russian account. */
export const RU_PII_KEYS = [
  'email',
  'password',
  'firstName',
  'lastName',
  'phone',
  'dateOfBirth',
  'avatarUrl',
  'diverProfile',
  'username',
  'bio',
  'appleSub',
  'googleSub',
  'pendingEmail',
  'emailChangeCode',
  'emailChangeExpires',
  'passwordResetCode',
  'passwordResetExpires',
  'oauthLinkCode',
  'oauthLinkExpires',
  'oauthLinkProvider',
  'oauthLinkSub',
  'accountDeleteCode',
  'accountDeleteExpires',
  'adminTotpSecret',
] as const;

export type RuPiiKey = (typeof RU_PII_KEYS)[number];

const DATE_KEYS = new Set<RuPiiKey>([
  'dateOfBirth',
  'emailChangeExpires',
  'passwordResetExpires',
  'oauthLinkExpires',
  'accountDeleteExpires',
]);

export const RU_RESTORE = Symbol('ruAccountRestore');

export type AccountRegionInput = {
  countryCode?: string | null;
  phone?: string | null;
  dataRegion?: string | null;
};

/**
 * Russian account PII is stored on the RU server.
 * Country RU wins. A +7 phone counts only until a country is set.
 * An account already marked `ru` stays there until a non-RU country is saved.
 */
export function storesAccountInRussia(input: AccountRegionInput): boolean {
  const country = (input.countryCode ?? '').trim().toUpperCase();
  if (country === 'RU') return true;
  if (country) return false;
  const phone = (input.phone ?? '').replace(/[\s()-]/g, '');
  if (phone.startsWith('+7')) return true;
  return (input.dataRegion ?? '').trim().toLowerCase() === 'ru';
}

export function hasAccountPii(user: Pick<User, 'email' | 'appleSub' | 'googleSub'>): boolean {
  return Boolean(
    user.email?.trim() || user.appleSub?.trim() || user.googleSub?.trim(),
  );
}

export function piiPayloadFromUser(user: User): Record<string, unknown> {
  const payload: Record<string, unknown> = {};
  for (const key of RU_PII_KEYS) {
    const value = user[key];
    payload[key] = value instanceof Date ? value.toISOString() : (value ?? null);
  }
  return payload;
}

export function applyPiiPayload(user: User, payload: Record<string, unknown> | null | undefined): void {
  if (!payload) return;
  for (const key of RU_PII_KEYS) {
    let value = payload[key];
    if (typeof value === 'string' && DATE_KEYS.has(key) && value) {
      const parsed = new Date(value);
      value = Number.isNaN(parsed.getTime()) ? value : parsed;
    }
    user[key] = (value ?? null) as never;
  }
}

export function blankPii(user: User): void {
  for (const key of RU_PII_KEYS) {
    user[key] = null as never;
  }
}

export function ensureUserId(user: User): string {
  if (!user.id) {
    user.id = randomUUID();
  }
  return user.id;
}

/** Indexed email for the RU table. Not a login address when the account has none. */
export function ruVaultEmail(userId: string, payload: Record<string, unknown>): string {
  const email = typeof payload.email === 'string' ? payload.email.trim().toLowerCase() : '';
  if (email) return email;
  return `missing-email.${userId}@users.dive-hub.internal`;
}
