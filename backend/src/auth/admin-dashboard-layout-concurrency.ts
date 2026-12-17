import { BadRequestException, ConflictException } from '@nestjs/common';

/** Non-negative integer rev for `diverProfile.adminDashboardLayout` optimistic concurrency. */
export function readAdminDashboardLayoutRev(
  diverProfile: Record<string, unknown> | null | undefined,
): number {
  const v = diverProfile?.['adminDashboardLayoutRev'];
  if (typeof v === 'number' && Number.isFinite(v) && v >= 0) {
    return Math.floor(v);
  }
  if (typeof v === 'string' && /^\d+$/.test(v.trim())) {
    return parseInt(v.trim(), 10);
  }
  return 0;
}

/**
 * When PATCH includes `adminDashboardLayout`, require `expectedAdminDashboardLayoutRev`
 * matching the server rev (missing expected allowed only while server rev is 0).
 * On success bump rev + `adminDashboardLayoutUpdatedAt`. Throws ConflictException (409) when stale.
 */
export function applyAdminDashboardLayoutConcurrency(
  prev: Record<string, unknown>,
  patch: Record<string, unknown>,
  merged: Record<string, unknown>,
): Record<string, unknown> {
  if (!Object.prototype.hasOwnProperty.call(patch, 'adminDashboardLayout')) {
    return merged;
  }
  const currentRev = readAdminDashboardLayoutRev(prev);
  const expectedRaw = patch['expectedAdminDashboardLayoutRev'];
  let expected: number | null = null;
  if (expectedRaw === undefined || expectedRaw === null) {
    expected = null;
  } else if (
    typeof expectedRaw === 'number' &&
    Number.isFinite(expectedRaw) &&
    expectedRaw >= 0
  ) {
    expected = Math.floor(expectedRaw);
  } else if (
    typeof expectedRaw === 'string' &&
    /^\d+$/.test(expectedRaw.trim())
  ) {
    expected = parseInt(expectedRaw.trim(), 10);
  } else {
    throw new BadRequestException(
      'expectedAdminDashboardLayoutRev must be a non-negative integer',
    );
  }
  if (expected === null) {
    if (currentRev !== 0) {
      throw new ConflictException({
        statusCode: 409,
        message:
          'adminDashboardLayout is stale; reload profile and retry with expectedAdminDashboardLayoutRev',
        code: 'ADMIN_DASHBOARD_LAYOUT_STALE',
        adminDashboardLayoutRev: currentRev,
        adminDashboardLayoutUpdatedAt:
          prev['adminDashboardLayoutUpdatedAt'] ?? null,
      });
    }
    expected = 0;
  }
  if (expected !== currentRev) {
    throw new ConflictException({
      statusCode: 409,
      message:
        'adminDashboardLayout is stale; reload profile and retry with expectedAdminDashboardLayoutRev',
      code: 'ADMIN_DASHBOARD_LAYOUT_STALE',
      adminDashboardLayoutRev: currentRev,
      adminDashboardLayoutUpdatedAt:
        prev['adminDashboardLayoutUpdatedAt'] ?? null,
    });
  }
  const next: Record<string, unknown> = { ...merged };
  next['adminDashboardLayoutRev'] = currentRev + 1;
  next['adminDashboardLayoutUpdatedAt'] = new Date().toISOString();
  delete next['expectedAdminDashboardLayoutRev'];
  return next;
}
