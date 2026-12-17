import { BadRequestException } from '@nestjs/common';

/** Matches UVM / ai-service `_VALID_ENGINES`. */
export const ALLOWED_UVM_ENGINES = new Set([
  'ai1',
  'ai2',
  'cursor',
  'seathru',
]);

/**
 * Refuse unexpected `:engine` path segments so the Nest proxy cannot amplify
 * load against arbitrary upstream UVM routes.
 */
export function assertAllowedUvmEngine(engine: string | undefined): string {
  const eng = String(engine ?? '')
    .trim()
    .toLowerCase();
  if (!ALLOWED_UVM_ENGINES.has(eng)) {
    throw new BadRequestException(
      'invalid engine (expected ai1, ai2, cursor, seathru)',
    );
  }
  return eng;
}
