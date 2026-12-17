import {
  DEFAULT_PUSH_RECIPIENT_CAP,
  MAX_PUSH_RECIPIENT_CAP,
  parseExplicitPushAudience,
} from './admin-notifications.audience';

describe('parseExplicitPushAudience', () => {
  it('rejects missing / empty audience', () => {
    expect(() => parseExplicitPushAudience(undefined)).toThrow(/required/i);
    expect(() => parseExplicitPushAudience({})).toThrow(/userIds|role|country/i);
    expect(() => parseExplicitPushAudience({ all: true })).toThrow(/not allowed/i);
  });

  it('accepts role filter with default cap', () => {
    const a = parseExplicitPushAudience({ role: 'DIVER_BASIC' });
    expect(a.role).toBe('DIVER_BASIC');
    expect(a.take).toBe(DEFAULT_PUSH_RECIPIENT_CAP);
    expect(a.userIds).toEqual([]);
  });

  it('caps take and validates userIds', () => {
    const id = '11111111-1111-4111-8111-111111111111';
    const a = parseExplicitPushAudience({
      userIds: [id, 'not-a-uuid', id],
      take: 50_000,
    });
    expect(a.userIds).toEqual([id]);
    expect(a.take).toBe(1);
  });

  it('respects MAX_PUSH_RECIPIENT_CAP for role audiences', () => {
    const a = parseExplicitPushAudience({
      countryCode: 'us',
      take: 99999,
    });
    expect(a.countryCode).toBe('US');
    expect(a.take).toBe(MAX_PUSH_RECIPIENT_CAP);
  });
});
