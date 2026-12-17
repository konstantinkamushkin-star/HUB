/**
 * Pure helpers for password-reset OTP (unit-tested; used by AuthService).
 */

import { createHmac, randomInt, timingSafeEqual } from 'crypto';

export function normalizePasswordResetEmail(raw: string): string {
  return String(raw ?? '')
    .trim()
    .toLowerCase();
}

/** Trim; remove spaces (e.g. paste "123 456" or thin spaces from email). */
export function normalizePasswordResetCode(raw: string): string {
  return String(raw ?? '')
    .replace(/\s/g, '')
    .trim();
}

/** Cryptographically strong 6-digit OTP (100000–999999). */
export function generatePasswordResetCode(): string {
  return String(randomInt(100000, 1000000));
}

/** HMAC-SHA256 hex digest; pepper must be a server secret (e.g. JWT_SECRET). */
export function hashPasswordResetCode(code: string, pepper: string): string {
  return createHmac('sha256', pepper)
    .update(normalizePasswordResetCode(code), 'utf8')
    .digest('hex');
}

/**
 * Constant-time compare of plaintext OTP against a stored HMAC hex hash.
 * Legacy plaintext rows never match (forces re-request).
 */
export function passwordResetCodeMatches(
  plainCode: string,
  storedHash: string | null | undefined,
  pepper: string,
): boolean {
  if (!storedHash || !pepper) return false;
  const normalizedStored = storedHash.trim().toLowerCase();
  if (!/^[a-f0-9]{64}$/.test(normalizedStored)) {
    return false;
  }
  const computed = hashPasswordResetCode(plainCode, pepper);
  try {
    return timingSafeEqual(
      Buffer.from(computed, 'utf8'),
      Buffer.from(normalizedStored, 'utf8'),
    );
  } catch {
    return false;
  }
}

export function passwordMeetsPolicy(password: string): boolean {
  if (!password || password.length < 8) return false;
  const hasLetter = /[a-zA-Z]/.test(password);
  const hasNumber = /\d/.test(password);
  return hasLetter && hasNumber;
}

export function isPrivateRelayEmail(email: string): boolean {
  return String(email ?? '')
    .toLowerCase()
    .includes('privaterelay.appleid.com');
}
