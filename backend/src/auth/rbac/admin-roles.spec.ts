import {
  AdminRole,
  adminRoleRank,
  canMutateTargetUserRole,
  canViewSensitiveUserPii,
} from './admin-roles';

describe('canViewSensitiveUserPii', () => {
  it('allows only SUPER_ADMIN and ADMIN', () => {
    expect(canViewSensitiveUserPii(AdminRole.SUPER_ADMIN)).toBe(true);
    expect(canViewSensitiveUserPii(AdminRole.ADMIN)).toBe(true);
    expect(canViewSensitiveUserPii(AdminRole.SUPPORT)).toBe(false);
    expect(canViewSensitiveUserPii(AdminRole.MODERATOR)).toBe(false);
    expect(canViewSensitiveUserPii('DIVER')).toBe(false);
  });
});

describe('canMutateTargetUserRole', () => {
  it('allows any staff to mutate non-admin users', () => {
    expect(canMutateTargetUserRole(AdminRole.SUPPORT, 'USER')).toBe(true);
    expect(canMutateTargetUserRole(AdminRole.ADMIN, 'DIVER')).toBe(true);
  });

  it('blocks SUPPORT/ADMIN from mutating SUPER_ADMIN or peer staff', () => {
    expect(
      canMutateTargetUserRole(AdminRole.SUPPORT, AdminRole.SUPER_ADMIN),
    ).toBe(false);
    expect(canMutateTargetUserRole(AdminRole.ADMIN, AdminRole.ADMIN)).toBe(
      false,
    );
    expect(canMutateTargetUserRole(AdminRole.SUPPORT, AdminRole.ADMIN)).toBe(
      false,
    );
  });

  it('allows SUPER_ADMIN to mutate lower staff but not peers', () => {
    expect(
      canMutateTargetUserRole(AdminRole.SUPER_ADMIN, AdminRole.SUPPORT),
    ).toBe(true);
    expect(
      canMutateTargetUserRole(AdminRole.SUPER_ADMIN, AdminRole.ADMIN),
    ).toBe(true);
    expect(
      canMutateTargetUserRole(AdminRole.SUPER_ADMIN, AdminRole.SUPER_ADMIN),
    ).toBe(false);
    expect(adminRoleRank(AdminRole.SUPER_ADMIN)).toBeGreaterThan(
      adminRoleRank(AdminRole.ADMIN),
    );
  });
});
