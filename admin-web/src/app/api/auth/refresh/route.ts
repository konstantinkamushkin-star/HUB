import { NextRequest, NextResponse } from "next/server";
import {
  REFRESH_COOKIE,
  clearAuthCookies,
  setAuthCookies,
} from "@/lib/session-cookies";
import { canAccessAdminPanel } from "@/lib/admin-roles";
import { requireSessionMutation } from "@/lib/same-origin";

export const runtime = "nodejs";
export const dynamic = "force-dynamic";

function backendOrigin(): string {
  const raw =
    process.env.BACKEND_URL ||
    process.env.NEXT_PUBLIC_API_URL ||
    "https://api.dive-hub.ru";
  return raw.replace(/\/$/, "");
}

/** Rotate access (and refresh) using httpOnly refresh cookie — never expose tokens to JS. */
export async function POST(req: NextRequest) {
  if (!requireSessionMutation(req)) {
    return NextResponse.json({ message: "Forbidden" }, { status: 403 });
  }

  const refreshToken = req.cookies.get(REFRESH_COOKIE)?.value?.trim();
  if (!refreshToken) {
    const res = NextResponse.json({ ok: false }, { status: 401 });
    clearAuthCookies(res);
    return res;
  }

  try {
    const upstream = await fetch(`${backendOrigin()}/api/auth/refresh`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ refreshToken }),
      cache: "no-store",
    });
    const text = await upstream.text();
    type RefreshBody = { accessToken?: string; refreshToken?: string };
    let data: RefreshBody | null = null;
    try {
      data = text ? (JSON.parse(text) as RefreshBody) : null;
    } catch {
      data = null;
    }
    if (!upstream.ok || !data?.accessToken) {
      const res = NextResponse.json({ ok: false }, { status: 401 });
      clearAuthCookies(res);
      return res;
    }
    const accessToken = data.accessToken;
    try {
      const me = await fetch(`${backendOrigin()}/api/auth/me`, {
        headers: { Authorization: `Bearer ${accessToken}` },
        cache: "no-store",
      });
      if (!me.ok) {
        const res = NextResponse.json({ ok: false }, { status: 401 });
        clearAuthCookies(res);
        return res;
      }
      const profile = (await me.json()) as { role?: string };
      if (!canAccessAdminPanel(profile.role)) {
        const res = NextResponse.json(
          { ok: false, message: "Admin role required" },
          { status: 403 },
        );
        clearAuthCookies(res);
        return res;
      }
    } catch {
      const res = NextResponse.json({ ok: false }, { status: 502 });
      clearAuthCookies(res);
      return res;
    }
    const res = NextResponse.json({ ok: true });
    setAuthCookies(res, {
      accessToken,
      refreshToken: data.refreshToken ?? refreshToken,
    });
    return res;
  } catch {
    return NextResponse.json({ ok: false }, { status: 502 });
  }
}
