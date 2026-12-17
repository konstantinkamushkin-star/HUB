/**
 * Resolve whether public media GET must present a valid signature.
 * Explicit env wins; when unset, default true outside development/local.
 */
export function resolvePublicMediaRequireSignature(
  rawEnv: string | undefined | null,
  nodeEnv: string | undefined | null,
): boolean {
  if (rawEnv != null && String(rawEnv).trim() !== '') {
    const v = String(rawEnv).trim().toLowerCase();
    return v === '1' || v === 'true' || v === 'yes' || v === 'on';
  }
  const env = String(nodeEnv ?? '')
    .trim()
    .toLowerCase();
  return env !== 'development' && env !== 'local';
}
