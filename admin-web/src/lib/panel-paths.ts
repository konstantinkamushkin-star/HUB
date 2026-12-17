/**
 * Authenticated admin panel path prefixes.
 * Keep in sync with `components/panel/nav-items.ts` (+ rare extras).
 */
export const PANEL_PATH_PREFIXES: string[] = [
  "/dashboard",
  "/analytics",
  "/users",
  "/roles",
  "/devices",
  "/dive-logs",
  "/dive-centers",
  "/shops",
  "/dive-sites",
  "/dive-site-contributions",
  "/marine-life",
  "/feed",
  "/comments",
  "/reports",
  "/verification",
  "/notifications",
  "/subscriptions",
  "/support",
  "/security",
  "/settings",
  "/feature-flags",
  "/audit-logs",
  "/integrations",
  "/cms",
  "/trip-import",
  "/import-export",
  "/merge",
  "/legal",
  "/search",
  "/data-jobs",
  "/billing",
];

export function isPanelPath(pathname: string): boolean {
  return PANEL_PATH_PREFIXES.some(
    (p) => pathname === p || pathname.startsWith(`${p}/`),
  );
}
