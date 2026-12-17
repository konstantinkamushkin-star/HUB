import { HttpException } from '@nestjs/common';

export const AUTH_FAILURE_REASON = Symbol('authFailureReason');

export type AuthFailureAction =
  | 'login'
  | 'register'
  | 'apple'
  | 'google'
  | 'admin_login'
  | 'admin_2fa';

type Tagged = { [AUTH_FAILURE_REASON]?: string };

export function withAuthFailureReason<T extends Error>(
  err: T,
  reason: string,
): T {
  (err as T & Tagged)[AUTH_FAILURE_REASON] = reason;
  return err;
}

export function getAuthFailureReason(err: unknown): string | null {
  if (!err || typeof err !== 'object') {
    return null;
  }
  const tagged = err as Tagged;
  const reason = tagged[AUTH_FAILURE_REASON];
  return typeof reason === 'string' && reason.trim()
    ? reason.trim()
    : null;
}

export function matchAuthFailureAction(
  url: string | undefined | null,
): AuthFailureAction | null {
  if (!url) {
    return null;
  }
  const path = url.split('?')[0].replace(/\/+$/, '').toLowerCase();
  if (path.endsWith('/auth/admin/2fa/verify')) {
    return 'admin_2fa';
  }
  if (path.endsWith('/auth/admin/login')) {
    return 'admin_login';
  }
  if (path.endsWith('/auth/login')) {
    return 'login';
  }
  if (path.endsWith('/auth/register')) {
    return 'register';
  }
  if (path.endsWith('/auth/apple')) {
    return 'apple';
  }
  if (path.endsWith('/auth/google')) {
    return 'google';
  }
  // Link step-up shares the same failure taxonomy as provider sign-in.
  if (
    path.endsWith('/auth/oauth/link') ||
    path.endsWith('/auth/oauth/link/send-code') ||
    path.endsWith('/auth/oauth/unlink')
  ) {
    return 'google';
  }
  return null;
}

export function validationMessagesFromException(err: unknown): string[] {
  if (!(err instanceof HttpException)) {
    return [];
  }
  const payload = err.getResponse();
  if (typeof payload === 'string') {
    return [payload];
  }
  if (!payload || typeof payload !== 'object') {
    return [];
  }
  const message = (payload as { message?: unknown }).message;
  if (Array.isArray(message)) {
    return message.map((item) => String(item)).filter(Boolean);
  }
  if (typeof message === 'string' && message.trim()) {
    return [message];
  }
  return [];
}

export function mapValidationReason(messages: string[]): string | null {
  if (messages.length === 0) {
    return null;
  }
  for (const raw of messages) {
    const msg = raw.toLowerCase();
    if (msg.includes('consent')) {
      return 'consent_required';
    }
    if (msg.includes('username')) {
      return 'invalid_username';
    }
    if (msg.includes('email')) {
      return 'invalid_email';
    }
    if (
      msg.includes('password') &&
      (msg.includes('longer') ||
        msg.includes('min') ||
        msg.includes('short') ||
        msg.includes('at least'))
    ) {
      return 'password_too_short';
    }
    if (msg.includes('password')) {
      return 'invalid_password';
    }
    if (msg.includes('phone')) {
      return 'invalid_phone';
    }
    if (msg.includes('firstname') || msg.includes('first name')) {
      return 'invalid_first_name';
    }
    if (msg.includes('lastname') || msg.includes('last name')) {
      return 'invalid_last_name';
    }
    if (msg.includes('idtoken') || msg.includes('id token')) {
      return 'invalid_id_token';
    }
    if (msg.includes('should not exist') || msg.includes('whitelist')) {
      return 'unexpected_fields';
    }
  }
  return 'validation_error';
}

export function fallbackAuthFailureReason(err: unknown): string {
  if (err instanceof HttpException) {
    const status = err.getStatus();
    if (status === 400) return 'bad_request';
    if (status === 401) return 'unauthorized';
    if (status === 403) return 'forbidden';
    if (status === 409) return 'conflict';
    if (status === 503) return 'service_unavailable';
    if (status >= 500) return 'server_error';
  }
  return 'server_error';
}

export function resolveAuthFailureReason(err: unknown): string {
  const tagged = getAuthFailureReason(err);
  if (tagged) {
    return tagged;
  }
  if (err instanceof HttpException && err.getStatus() === 400) {
    const mapped = mapValidationReason(validationMessagesFromException(err));
    if (mapped) {
      return mapped;
    }
  }
  return fallbackAuthFailureReason(err);
}
