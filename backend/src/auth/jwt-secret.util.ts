import { ConfigService } from '@nestjs/config';

/** Explicit local/dev only — never when NODE_ENV is unset, staging, or production. */
export function allowsJwtDevFallback(nodeEnv: string | undefined): boolean {
  return nodeEnv === 'development' || nodeEnv === 'local';
}

/**
 * Resolve JWT signing secret. Falls back to a fixed dev key only when
 * NODE_ENV is explicitly `development` or `local`.
 */
export function resolveJwtSecret(configService: ConfigService): string {
  const jwtSecret = configService.get<string>('JWT_SECRET')?.trim();
  if (jwtSecret) {
    return jwtSecret;
  }
  const nodeEnv = configService.get<string>('NODE_ENV');
  if (!allowsJwtDevFallback(nodeEnv)) {
    throw new Error(
      'JWT_SECRET is required (set it, or use NODE_ENV=development|local for the dev-only fallback)',
    );
  }
  return 'dev-only-secret-key';
}
