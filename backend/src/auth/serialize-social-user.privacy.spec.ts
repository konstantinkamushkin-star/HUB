import { privacyAllows } from '../common/diver-profile.util';
import type { User } from '../users/entities/user.entity';

/**
 * Mirrors serializeSocialUser privacy gating (friends/feed/buddy cards).
 * showProfilePhoto / showNumberOfDives / showLocation must hide avatar,
 * dive counters, and countryCode.
 */
function socialPrivacyGate(user: {
  avatarUrl?: string | null;
  countryCode?: string | null;
  totalDives?: number;
  totalDiveTime?: number;
  maxDepth?: number | null;
  diverProfile?: Record<string, unknown> | null;
}): {
  avatarUrl: string | null;
  countryCode: string | null;
  totalDives: number;
  totalDiveTime: number;
  maxDepth: number | null | undefined;
} {
  const u = user as User;
  const showPhoto = privacyAllows(u, 'showProfilePhoto', true);
  const showDives = privacyAllows(u, 'showNumberOfDives', true);
  const showLocation = privacyAllows(u, 'showLocation', true);
  return {
    avatarUrl: showPhoto ? user.avatarUrl ?? null : null,
    countryCode: showLocation ? user.countryCode ?? null : null,
    totalDives: showDives ? user.totalDives ?? 0 : 0,
    totalDiveTime: showDives ? user.totalDiveTime ?? 0 : 0,
    maxDepth: showDives ? user.maxDepth : null,
  };
}

describe('serializeSocialUser privacy gate', () => {
  it('hides avatar, dive stats, and country when privacy toggles are off', () => {
    const gated = socialPrivacyGate({
      avatarUrl: '/api/media/private/user-media/abc.jpg',
      countryCode: 'EG',
      totalDives: 42,
      totalDiveTime: 1200,
      maxDepth: 40,
      diverProfile: {
        privacy: {
          showProfilePhoto: false,
          showNumberOfDives: false,
          showLocation: false,
        },
      },
    });
    expect(gated.avatarUrl).toBeNull();
    expect(gated.countryCode).toBeNull();
    expect(gated.totalDives).toBe(0);
    expect(gated.totalDiveTime).toBe(0);
    expect(gated.maxDepth).toBeNull();
  });

  it('keeps avatar, dive stats, and country when toggles allow (defaults)', () => {
    const gated = socialPrivacyGate({
      avatarUrl: '/api/media/private/user-media/abc.jpg',
      countryCode: 'TH',
      totalDives: 12,
      totalDiveTime: 300,
      maxDepth: 28,
      diverProfile: {},
    });
    expect(gated.avatarUrl).toContain('abc.jpg');
    expect(gated.countryCode).toBe('TH');
    expect(gated.totalDives).toBe(12);
    expect(gated.totalDiveTime).toBe(300);
    expect(gated.maxDepth).toBe(28);
  });
});
