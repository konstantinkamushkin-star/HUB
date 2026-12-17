/** Roles allowed into the DiveHub admin panel shell. */
export const PANEL_ROLES = new Set([
  "SUPER_ADMIN",
  "ADMIN",
  "MODERATOR",
  "SUPPORT",
  "CONTENT_MANAGER",
  "FINANCE_MANAGER",
]);

export function canAccessAdminPanel(role?: string): boolean {
  if (!role) return false;
  return PANEL_ROLES.has(role);
}
