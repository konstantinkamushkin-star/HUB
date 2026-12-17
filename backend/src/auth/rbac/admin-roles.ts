export enum AdminRole {
  SUPER_ADMIN = 'SUPER_ADMIN',
  ADMIN = 'ADMIN',
  MODERATOR = 'MODERATOR',
  SUPPORT = 'SUPPORT',
  CONTENT_MANAGER = 'CONTENT_MANAGER',
  FINANCE_MANAGER = 'FINANCE_MANAGER',
}

export const ALL_ADMIN_ROLES: AdminRole[] = [
  AdminRole.SUPER_ADMIN,
  AdminRole.ADMIN,
  AdminRole.MODERATOR,
  AdminRole.SUPPORT,
  AdminRole.CONTENT_MANAGER,
  AdminRole.FINANCE_MANAGER,
];

export function isAdminRole(role?: string): role is AdminRole {
  if (!role) return false;
  return ALL_ADMIN_ROLES.includes(role as AdminRole);
}

/**
 * Privilege rank for mutating other staff accounts.
 * Higher number = more privileged. Non-admin roles rank 0.
 */
export function adminRoleRank(role?: string | null): number {
  const r = String(role ?? '').trim().toUpperCase();
  switch (r) {
    case AdminRole.SUPER_ADMIN:
      return 100;
    case AdminRole.ADMIN:
      return 80;
    case AdminRole.MODERATOR:
      return 50;
    case AdminRole.SUPPORT:
      return 40;
    case AdminRole.CONTENT_MANAGER:
      return 30;
    case AdminRole.FINANCE_MANAGER:
      return 30;
    default:
      return 0;
  }
}

/**
 * Whether `actorRole` may ban/delete/re-role `targetRole`.
 * - Never allow acting on an equal-or-higher admin-role target unless actor is SUPER_ADMIN
 *   and strictly above the target (SUPER_ADMIN may mutate ADMIN/SUPPORT/…).
 * - SUPPORT/ADMIN must not touch any isAdminRole account (including peers).
 * - Non-admin targets are always mutable by anyone with the permission gate.
 */
export function canMutateTargetUserRole(
  actorRole?: string | null,
  targetRole?: string | null,
): boolean {
  const targetIsStaff = isAdminRole(targetRole ?? undefined);
  if (!targetIsStaff) return true;
  const actorRank = adminRoleRank(actorRole);
  const targetRank = adminRoleRank(targetRole);
  // Only SUPER_ADMIN (100) may mutate other staff, and only strictly below them.
  if (actorRank < adminRoleRank(AdminRole.SUPER_ADMIN)) {
    return false;
  }
  return actorRank > targetRank;
}

/**
 * Emergency / medical diverProfile blobs and full GDPR export payloads.
 * SUPPORT has MANAGE_USERS for tickets but must not read medical/emergency PII.
 */
export function canViewSensitiveUserPii(actorRole?: string | null): boolean {
  const r = String(actorRole ?? '')
    .trim()
    .toUpperCase();
  return r === AdminRole.SUPER_ADMIN || r === AdminRole.ADMIN;
}
