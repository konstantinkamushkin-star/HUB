import type { NextRequest } from "next/server";

/** Same-origin / same-site check for admin session-mutating routes. */
export function sameOrigin(req: NextRequest): boolean {
  const host = req.headers.get("host");
  if (!host) return false;
  const origin = req.headers.get("origin");
  if (origin && origin !== "null") {
    try {
      return new URL(origin).host === host;
    } catch {
      return false;
    }
  }
  const referer = req.headers.get("referer");
  if (referer) {
    try {
      return new URL(referer).host === host;
    } catch {
      return false;
    }
  }
  // Native WebViews sometimes omit Origin; require Sec-Fetch-Site when present.
  const site = req.headers.get("sec-fetch-site");
  if (site === "same-origin" || site === "same-site") return true;
  return false;
}

export function requireSessionMutation(req: NextRequest): boolean {
  return sameOrigin(req) && req.headers.get("x-divehub-session") === "1";
}
