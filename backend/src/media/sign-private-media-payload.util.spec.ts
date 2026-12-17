import { createHmac } from 'crypto';
import { signPrivateMediaInPayload } from './sign-private-media-payload.util';
import {
  extractPrivateMediaName,
  extractPublicMediaName,
} from './media-signed-url.util';

describe('signPrivateMediaInPayload', () => {
  const secret = 'test-signing-secret';
  const name = 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
  const canonical = `/api/media/private/${name}`;
  const publicName = 'bbbbbbbb-bbbb-cccc-dddd-eeeeeeeeeeee.jpg';
  const publicPath = `/api/media/files/${publicName}`;

  it('re-signs nested avatarUrl / photoURL / cardImageUrl / arrays', () => {
    const exp = Math.floor(Date.now() / 1000) - 60;
    const sig = createHmac('sha256', secret)
      .update(`media-private:v1:${name}:${exp}`, 'utf8')
      .digest('base64url');
    const stale = `${canonical}?exp=${exp}&sig=${encodeURIComponent(sig)}`;

    const input = {
      user: { avatarUrl: stale, photoURL: stale },
      cardImageUrl: canonical,
      photos: [stale, publicPath],
      nested: [{ userAvatarURL: stale }],
      keep: 'hello',
      n: 42,
    };

    const out = signPrivateMediaInPayload(input, secret) as typeof input;
    expect(extractPrivateMediaName(out.user.avatarUrl)).toBe(name);
    expect(out.user.avatarUrl).toContain('sig=');
    expect(out.user.avatarUrl).not.toBe(stale);
    expect(extractPrivateMediaName(out.user.photoURL)).toBe(name);
    expect(extractPrivateMediaName(out.cardImageUrl)).toBe(name);
    expect(extractPrivateMediaName(out.photos[0])).toBe(name);
    expect(extractPublicMediaName(out.photos[1])).toBe(publicName);
    expect(out.photos[1]).toContain('sig=');
    expect(extractPrivateMediaName(out.nested[0].userAvatarURL)).toBe(name);
    expect(out.keep).toBe('hello');
    expect(out.n).toBe(42);
  });

  it('leaves non-media payloads identity-equal when unchanged', () => {
    const input = { a: 1, b: ['x'], c: { d: true } };
    expect(signPrivateMediaInPayload(input, secret)).toBe(input);
  });
});
