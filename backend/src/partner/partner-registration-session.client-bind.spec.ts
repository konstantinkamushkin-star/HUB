import { PartnerRegistrationSessionService } from './partner-registration-session.service';

describe('PartnerRegistrationSessionService.clientBindFromIp', () => {
  it('returns null for empty / loopback / unknown', () => {
    expect(PartnerRegistrationSessionService.clientBindFromIp(undefined)).toBe(
      null,
    );
    expect(PartnerRegistrationSessionService.clientBindFromIp('')).toBe(null);
    expect(PartnerRegistrationSessionService.clientBindFromIp('127.0.0.1')).toBe(
      null,
    );
    expect(PartnerRegistrationSessionService.clientBindFromIp('::1')).toBe(
      null,
    );
    expect(PartnerRegistrationSessionService.clientBindFromIp('unknown')).toBe(
      null,
    );
  });

  it('is stable and distinct for real client IPs', () => {
    const a = PartnerRegistrationSessionService.clientBindFromIp('203.0.113.10');
    const b = PartnerRegistrationSessionService.clientBindFromIp('203.0.113.10');
    const c = PartnerRegistrationSessionService.clientBindFromIp('203.0.113.11');
    expect(a).toBeTruthy();
    expect(a).toBe(b);
    expect(a).not.toBe(c);
    expect(String(a).length).toBe(32);
  });
});
