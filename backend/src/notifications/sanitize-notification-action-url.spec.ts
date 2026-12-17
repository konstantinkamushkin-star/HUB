import { sanitizeNotificationActionUrl } from './sanitize-notification-action-url';

describe('sanitizeNotificationActionUrl', () => {
  it('allows divehub deep links', () => {
    expect(
      sanitizeNotificationActionUrl('divehub://bookings?bookingId=abc'),
    ).toBe('divehub://bookings?bookingId=abc');
  });

  it('rejects https phishing targets', () => {
    expect(
      sanitizeNotificationActionUrl('https://evil.example/phish'),
    ).toBeNull();
  });

  it('rejects custom schemes', () => {
    expect(sanitizeNotificationActionUrl('javascript:alert(1)')).toBeNull();
    expect(sanitizeNotificationActionUrl('tel:+15551212')).toBeNull();
  });

  it('returns null for empty', () => {
    expect(sanitizeNotificationActionUrl('  ')).toBeNull();
    expect(sanitizeNotificationActionUrl(null)).toBeNull();
  });
});
