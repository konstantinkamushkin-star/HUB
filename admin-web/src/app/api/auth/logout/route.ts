import { NextRequest, NextResponse } from "next/server";
import {
  ACCESS_COOKIE,
  REFRESH_COOKIE,
  clearAuthCookies,
} from "@/lib/session-cookies";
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

/** Revoke Nest session using httpOnly cookies, then clear them. */
export async function POST(req: NextRequest) {
  if (!requireSessionMutation(req)) {
    return NextResponse.json({ message: "Forbidden" }, { status: 403 });
  }

  const accessToken = req.cookies.get(ACCESS_COOKIE)?.value?.trim();
  const refreshToken = req.cookies.get(REFRESH_COOKIE)?.value?.trim();

  let allSessions = false;
  try {
    const body = (await req.json()) as { allSessions?: boolean };
    allSessions = Boolean(body.allSessions);
  } catch {
    // empty body ok
  }

  if (accessToken || refreshToken) {
    try {
      await fetch(`${backendOrigin()}/api/auth/logout`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
        },
        body: JSON.stringify({
          refreshToken: refreshToken || undefined,
          accessToken: accessToken || undefined,
          allSessions,
        }),
        cache: "no-store",
      });
    } catch {
      // still clear cookies
    }
  }

  const res = NextResponse.json({ ok: true });
  clearAuthCookies(res);
  return res;
}
