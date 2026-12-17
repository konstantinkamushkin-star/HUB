import { NextRequest, NextResponse } from "next/server";
import {
  ACCESS_COOKIE,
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

/**
 * Probe: verify access JWT via Nest /auth/me when present.
 * Refresh-only cookies report authenticated so the client can rotate.
 * Never returns tokens.
 */
export async function GET(req: NextRequest) {
  const access = req.cookies.get(ACCESS_COOKIE)?.value?.trim();
  const refresh = req.cookies.get(REFRESH_COOKIE)?.value?.trim();

  if (access) {
    try {
      const me = await fetch(`${backendOrigin()}/api/auth/me`, {
        headers: { Authorization: `Bearer ${access}` },
        cache: "no-store",
      });
      if (me.ok) {
        const profile = (await me.json()) as { role?: string };
        if (!canAccessAdminPanel(profile.role)) {
          const res = NextResponse.json({
            authenticated: false,
            hasAccess: false,
            hasRefresh: Boolean(refresh),
          });
          clearAuthCookies(res);
          return res;
        }
        return NextResponse.json({
          authenticated: true,
          hasAccess: true,
          hasRefresh: Boolean(refresh),
          role: profile.role ?? null,
        });
      }
    } catch {
      // fall through — maybe refresh can recover
    }
  }

  if (refresh) {
    return NextResponse.json({
      authenticated: true,
      hasAccess: false,
      hasRefresh: true,
    });
  }

  return NextResponse.json({
    authenticated: false,
    hasAccess: false,
    hasRefresh: false,
  });
}

/**
 * Store JWTs in httpOnly cookies.
 * Guards: same-origin + custom header + verify access JWT via Nest /auth/me.
 */
export async function POST(req: NextRequest) {
  if (!requireSessionMutation(req)) {
    return NextResponse.json({ message: "Forbidden" }, { status: 403 });
  }

  let body: { accessToken?: string; refreshToken?: string | null };
  try {
    body = (await req.json()) as typeof body;
  } catch {
    return NextResponse.json({ message: "Invalid JSON" }, { status: 400 });
  }
  const accessToken = body.accessToken?.trim();
  if (!accessToken) {
    return NextResponse.json({ message: "accessToken required" }, { status: 400 });
  }

  try {
    const me = await fetch(`${backendOrigin()}/api/auth/me`, {
      headers: { Authorization: `Bearer ${accessToken}` },
      cache: "no-store",
    });
    if (!me.ok) {
      return NextResponse.json({ message: "Invalid session" }, { status: 401 });
    }
    const profile = (await me.json()) as { role?: string };
    if (!canAccessAdminPanel(profile.role)) {
      return NextResponse.json(
        { message: "Admin role required" },
        { status: 403 },
      );
    }
  } catch {
    return NextResponse.json({ message: "Auth verify failed" }, { status: 502 });
  }

  const res = NextResponse.json({ ok: true });
  setAuthCookies(res, {
    accessToken,
    refreshToken: body.refreshToken ?? null,
  });
  return res;
}

export async function DELETE(req: NextRequest) {
  if (!requireSessionMutation(req)) {
    return NextResponse.json({ message: "Forbidden" }, { status: 403 });
  }
  const res = NextResponse.json({ ok: true });
  clearAuthCookies(res);
  return res;
}
