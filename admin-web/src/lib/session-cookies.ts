import type { NextResponse } from "next/server";

export const ACCESS_COOKIE = "dh_admin_at";
export const REFRESH_COOKIE = "dh_admin_rt";

const isProd = process.env.NODE_ENV === "production";

/** Access JWT — short-lived; refresh stays longer. */
export function accessCookieOptions(maxAgeSec = 60 * 60 * 12) {
  return {
    httpOnly: true,
    secure: isProd,
    sameSite: "lax" as const,
    path: "/",
    maxAge: maxAgeSec,
  };
}

export function refreshCookieOptions(maxAgeSec = 60 * 60 * 24 * 30) {
  return {
    httpOnly: true,
    secure: isProd,
    sameSite: "lax" as const,
    path: "/",
    maxAge: maxAgeSec,
  };
}

export function clearAuthCookies(res: NextResponse): void {
  res.cookies.set(ACCESS_COOKIE, "", { ...accessCookieOptions(0), maxAge: 0 });
  res.cookies.set(REFRESH_COOKIE, "", { ...refreshCookieOptions(0), maxAge: 0 });
}

export function setAuthCookies(
  res: NextResponse,
  tokens: { accessToken: string; refreshToken?: string | null },
): void {
  res.cookies.set(ACCESS_COOKIE, tokens.accessToken, accessCookieOptions());
  if (tokens.refreshToken) {
    res.cookies.set(REFRESH_COOKIE, tokens.refreshToken, refreshCookieOptions());
  }
}
