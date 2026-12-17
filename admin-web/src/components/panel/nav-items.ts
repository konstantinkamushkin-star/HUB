import type { PanelGroup } from "@/lib/panel-copy";

export type NavItem = {
  href: string;
  group: PanelGroup;
};

/** Panel sections. Labels come from panel-copy for the active language. */
export const NAV_ITEMS: NavItem[] = [
  { group: "overview", href: "/dashboard" },
  { group: "overview", href: "/analytics" },
  { group: "people", href: "/users" },
  { group: "people", href: "/roles" },
  { group: "people", href: "/devices" },
  { group: "diving", href: "/dive-logs" },
  { group: "diving", href: "/dive-centers" },
  { group: "diving", href: "/shops" },
  { group: "diving", href: "/dive-sites" },
  { group: "diving", href: "/dive-site-contributions" },
  { group: "diving", href: "/marine-life" },
  { group: "content", href: "/feed" },
  { group: "content", href: "/comments" },
  { group: "moderation", href: "/reports" },
  { group: "moderation", href: "/verification" },
  { group: "comms", href: "/notifications" },
  { group: "finance", href: "/subscriptions" },
  { group: "support", href: "/support" },
  { group: "system", href: "/security" },
  { group: "system", href: "/settings" },
  { group: "system", href: "/feature-flags" },
  { group: "system", href: "/audit-logs" },
  { group: "system", href: "/integrations" },
  { group: "system", href: "/cms" },
  { group: "data", href: "/trip-import" },
  { group: "data", href: "/import-export" },
  { group: "data", href: "/merge" },
  { group: "data", href: "/legal" },
];
