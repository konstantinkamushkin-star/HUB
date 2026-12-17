import { ServiceUnavailableException } from '@nestjs/common';

const LOCAL_UVM_DEFAULT = 'http://127.0.0.1:8010';

/**
 * Resolve UVM base URL for photo/video proxy.
 * Production must set UVM_URL explicitly — never silently fall back to loopback.
 * Non-production may use the local default when unset.
 */
export function resolveUvmBaseUrl(): string {
  const raw = process.env.UVM_URL?.trim();
  if (raw) {
    return raw.replace(/\/$/, '');
  }
  const isProduction = process.env.NODE_ENV === 'production';
  if (isProduction) {
    throw new ServiceUnavailableException(
      'UVM_URL is required in production (refusing silent loopback default)',
    );
  }
  return LOCAL_UVM_DEFAULT;
}
