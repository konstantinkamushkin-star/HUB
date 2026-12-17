import { isAccessJwtPayload } from './access-jwt-payload.util';

describe('isAccessJwtPayload', () => {
  it('accepts typ:access with sub + jti', () => {
    expect(
      isAccessJwtPayload({
        sub: 'user-1',
        typ: 'access',
        jti: 'jti-1',
      }),
    ).toBe(true);
  });

  it('rejects access without jti (logout denylist would be a no-op)', () => {
    expect(
      isAccessJwtPayload({
        sub: 'user-1',
        typ: 'access',
      }),
    ).toBe(false);
  });

  it('rejects refresh and purpose tokens', () => {
    expect(
      isAccessJwtPayload({
        sub: 'user-1',
        typ: 'refresh',
        jti: 'jti-1',
      }),
    ).toBe(false);
    expect(
      isAccessJwtPayload({
        sub: 'user-1',
        typ: 'access',
        jti: 'jti-1',
        purpose: 'admin_pre_2fa',
      }),
    ).toBe(false);
  });
});
