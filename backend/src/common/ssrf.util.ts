import { BadRequestException } from '@nestjs/common';

/**
 * Reject non-http(s) URLs and private/metadata hosts before server-side fetch.
 */
export function assertFetchableUrl(raw: string): URL {
  let u: URL;
  try {
    u = new URL(raw);
  } catch {
    throw new BadRequestException('Некорректный URL');
  }
  if (u.protocol !== 'http:' && u.protocol !== 'https:') {
    throw new BadRequestException('Разрешены только http/https');
  }
  const host = u.hostname.toLowerCase().replace(/^\[|\]$/g, '');
  if (
    host === 'localhost' ||
    host === '127.0.0.1' ||
    host === '0.0.0.0' ||
    host === '::1' ||
    host === '::' ||
    host.endsWith('.localhost') ||
    host.endsWith('.local') ||
    host.endsWith('.internal')
  ) {
    throw new BadRequestException('Запрещённый хост');
  }
  if (
    /^10\./.test(host) ||
    /^127\./.test(host) ||
    /^192\.168\./.test(host) ||
    /^172\.(1[6-9]|2\d|3[01])\./.test(host) ||
    /^169\.254\./.test(host) ||
    /^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\./.test(host) ||
    host === '169.254.169.254' ||
    host === 'metadata.google.internal'
  ) {
    throw new BadRequestException('Запрещены частные адреса');
  }
  if (
    host.startsWith('fc') ||
    host.startsWith('fd') ||
    host.startsWith('fe80:') ||
    host === '::1' ||
    /^::ffff:(127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|169\.254\.)/i.test(
      host,
    )
  ) {
    throw new BadRequestException('Запрещены частные адреса');
  }
  return u;
}

const GOOGLE_SHEET_HOSTS = new Set([
  'docs.google.com',
  'spreadsheets.google.com',
  'drive.google.com',
  'www.googleapis.com',
]);

/** Catalog import may only pull from Google Sheets export hosts. */
export function assertGoogleSheetFetchUrl(raw: string): URL {
  const u = assertFetchableUrl(raw);
  const host = u.hostname.toLowerCase();
  if (!GOOGLE_SHEET_HOSTS.has(host)) {
    throw new BadRequestException(
      'Импорт каталога разрешён только с docs.google.com / spreadsheets.google.com',
    );
  }
  return u;
}
