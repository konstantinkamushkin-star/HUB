import { createHmac } from 'crypto';
import {
  extractPrivateMediaName,
  extractPublicMediaName,
  refreshPrivateMediaSignature,
  refreshPublicMediaSignature,
  signPrivateMediaPath,
  signPublicMediaPath,
  verifyPrivateMediaSignature,
  verifyPrivateMediaSignatureAllowExpired,
  verifyPublicMediaSignature,
  withFreshMediaSignature,
  withFreshPrivateMediaSignature,
  withFreshPublicMediaSignature,
} from './media-signed-url.util';

describe('media-signed-url.util', () => {
  const secret = 'test-signing-secret';
  const cid = '11111111-2222-4333-8444-555555555555';

  it('signs and verifies a private media path', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const signed = signPrivateMediaPath(name, secret, 600);
    expect(signed.startsWith(`/api/media/private/${name}?`)).toBe(true);
    const u = new URL(signed, 'http://localhost');
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
      ),
    ).toBe(true);
  });

  it('binds conversationId into HMAC and query', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const signed = signPrivateMediaPath(name, secret, {
      ttlSec: 600,
      conversationId: cid,
    });
    const u = new URL(signed, 'http://localhost');
    expect(u.searchParams.get('cid')).toBe(cid);
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
        cid,
      ),
    ).toBe(true);
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
      ),
    ).toBe(false);
  });

  it('binds ownerUserId into HMAC and query', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const uid = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';
    const signed = signPrivateMediaPath(name, secret, {
      ttlSec: 600,
      ownerUserId: uid,
    });
    const u = new URL(signed, 'http://localhost');
    expect(u.searchParams.get('uid')).toBe(uid);
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
        null,
        uid,
      ),
    ).toBe(true);
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
      ),
    ).toBe(false);
    const next = refreshPrivateMediaSignature(signed, secret);
    expect(next).toContain(`uid=${uid}`);
  });

  it('strips uid when ownerUserId is null (avatar Coil path)', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const uid = 'aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee';
    const withUid = signPrivateMediaPath(name, secret, {
      ttlSec: 600,
      ownerUserId: uid,
    });
    expect(withUid).toContain('uid=');
    const avatar = withFreshPrivateMediaSignature(withUid, secret, {
      ownerUserId: null,
    });
    expect(avatar).toBeTruthy();
    expect(avatar!).not.toContain('uid=');
    const u = new URL(avatar!, 'http://localhost');
    expect(
      verifyPrivateMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
      ),
    ).toBe(true);
  });

  it('rejects expired or tampered signatures', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    expect(verifyPrivateMediaSignature(name, '1', 'deadbeef', secret)).toBe(
      false,
    );
  });

  it('allow-expired verify + refreshPrivateMediaSignature', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const exp = Math.floor(Date.now() / 1000) - 10;
    const sig = createHmac('sha256', secret)
      .update(`media-private:v1:${name}:${exp}`, 'utf8')
      .digest('base64url');
    const expired = `/api/media/private/${name}?exp=${exp}&sig=${encodeURIComponent(sig)}`;
    expect(
      verifyPrivateMediaSignature(name, String(exp), sig, secret),
    ).toBe(false);
    expect(
      verifyPrivateMediaSignatureAllowExpired(name, String(exp), sig, secret),
    ).toBe(true);
    const next = refreshPrivateMediaSignature(expired, secret);
    expect(next).toContain('sig=');
    expect(extractPrivateMediaName(next!)).toBe(name);
    expect(refreshPrivateMediaSignature(`/api/media/private/${name}`, secret)).toBeNull();
    expect(refreshPrivateMediaSignature(expired + 'x', secret)).toBeNull();
  });

  it('extracts name and refreshes signature', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.png';
    const canonical = `/api/media/private/${name}`;
    expect(extractPrivateMediaName(canonical)).toBe(name);
    const refreshed = withFreshPrivateMediaSignature(canonical, secret);
    expect(extractPrivateMediaName(refreshed!)).toBe(name);
    expect(refreshed).toContain('sig=');
  });

  it('leaves public media URLs unchanged for private-only helper', () => {
    const pub = '/api/media/files/aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    expect(withFreshPrivateMediaSignature(pub, secret)).toBe(pub);
  });

  it('signs and verifies public media paths', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const signed = signPublicMediaPath(name, secret, 600);
    expect(signed.startsWith(`/api/media/files/${name}?`)).toBe(true);
    const u = new URL(signed, 'http://localhost');
    expect(
      verifyPublicMediaSignature(
        name,
        u.searchParams.get('exp') ?? undefined,
        u.searchParams.get('sig') ?? undefined,
        secret,
      ),
    ).toBe(true);
    expect(extractPublicMediaName(signed)).toBe(name);
    const fresh = withFreshPublicMediaSignature(
      `/api/media/files/${name}`,
      secret,
    );
    expect(fresh).toContain('sig=');
    expect(withFreshMediaSignature(`/api/media/files/${name}`, secret)).toContain(
      'sig=',
    );
  });

  it('allow-expired verify + refreshPublicMediaSignature', () => {
    const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
    const exp = Math.floor(Date.now() / 1000) - 10;
    const sig = createHmac('sha256', secret)
      .update(`media-public:v1:${name}:${exp}`, 'utf8')
      .digest('base64url');
    const expired = `/api/media/files/${name}?exp=${exp}&sig=${encodeURIComponent(sig)}`;
    expect(
      verifyPublicMediaSignature(name, String(exp), sig, secret),
    ).toBe(false);
    const next = refreshPublicMediaSignature(expired, secret);
    expect(next).toContain('sig=');
    expect(extractPublicMediaName(next!)).toBe(name);
    expect(refreshPublicMediaSignature(`/api/media/files/${name}`, secret)).toBeNull();
    expect(refreshPublicMediaSignature(expired + 'x', secret)).toBeNull();
  });
});
