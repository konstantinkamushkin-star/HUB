import { resolvePublicMediaRequireSignature } from './media-public-require-signature.util';

describe('resolvePublicMediaRequireSignature', () => {
  it('defaults to true when unset outside development/local', () => {
    expect(resolvePublicMediaRequireSignature(undefined, 'production')).toBe(
      true,
    );
    expect(resolvePublicMediaRequireSignature('', 'staging')).toBe(true);
    expect(resolvePublicMediaRequireSignature(null, undefined)).toBe(true);
  });

  it('defaults to false when unset in development/local', () => {
    expect(resolvePublicMediaRequireSignature(undefined, 'development')).toBe(
      false,
    );
    expect(resolvePublicMediaRequireSignature(undefined, 'local')).toBe(false);
  });

  it('honors explicit env overrides', () => {
    expect(resolvePublicMediaRequireSignature('false', 'production')).toBe(
      false,
    );
    expect(resolvePublicMediaRequireSignature('true', 'development')).toBe(
      true,
    );
    expect(resolvePublicMediaRequireSignature('1', 'development')).toBe(true);
  });
});
