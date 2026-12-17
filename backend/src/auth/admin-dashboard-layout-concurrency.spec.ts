import { BadRequestException, ConflictException } from '@nestjs/common';
import {
  applyAdminDashboardLayoutConcurrency,
  readAdminDashboardLayoutRev,
} from './admin-dashboard-layout-concurrency';

describe('adminDashboardLayout concurrency', () => {
  it('readAdminDashboardLayoutRev defaults to 0', () => {
    expect(readAdminDashboardLayoutRev(null)).toBe(0);
    expect(readAdminDashboardLayoutRev({})).toBe(0);
    expect(readAdminDashboardLayoutRev({ adminDashboardLayoutRev: 3 })).toBe(3);
  });

  it('ignores patches that do not touch adminDashboardLayout', () => {
    const prev = { adminDashboardLayoutRev: 2 };
    const patch = { city: 'Eilat' };
    const merged = { ...prev, city: 'Eilat' };
    expect(
      applyAdminDashboardLayoutConcurrency(prev, patch, merged),
    ).toEqual(merged);
  });

  it('bumps rev when expected matches', () => {
    const prev = {
      adminDashboardLayoutRev: 1,
      adminDashboardLayout: { managed: true },
    };
    const patch = {
      adminDashboardLayout: { managed: false },
      expectedAdminDashboardLayoutRev: 1,
    };
    const merged = { adminDashboardLayout: { managed: false } };
    const next = applyAdminDashboardLayoutConcurrency(prev, patch, merged);
    expect(next.adminDashboardLayoutRev).toBe(2);
    expect(typeof next.adminDashboardLayoutUpdatedAt).toBe('string');
    expect(next.expectedAdminDashboardLayoutRev).toBeUndefined();
  });

  it('allows missing expected only when server rev is 0', () => {
    const prev = {};
    const patch = { adminDashboardLayout: { kpi: true } };
    const next = applyAdminDashboardLayoutConcurrency(prev, patch, {
      adminDashboardLayout: { kpi: true },
    });
    expect(next.adminDashboardLayoutRev).toBe(1);
  });

  it('409 when expected missing and server rev > 0', () => {
    expect(() =>
      applyAdminDashboardLayoutConcurrency(
        { adminDashboardLayoutRev: 2 },
        { adminDashboardLayout: {} },
        { adminDashboardLayout: {} },
      ),
    ).toThrow(ConflictException);
  });

  it('409 when expected does not match', () => {
    expect(() =>
      applyAdminDashboardLayoutConcurrency(
        { adminDashboardLayoutRev: 4 },
        { adminDashboardLayout: {}, expectedAdminDashboardLayoutRev: 3 },
        { adminDashboardLayout: {} },
      ),
    ).toThrow(ConflictException);
  });

  it('400 on invalid expected', () => {
    expect(() =>
      applyAdminDashboardLayoutConcurrency(
        {},
        { adminDashboardLayout: {}, expectedAdminDashboardLayoutRev: -1 },
        { adminDashboardLayout: {} },
      ),
    ).toThrow(BadRequestException);
  });
});
