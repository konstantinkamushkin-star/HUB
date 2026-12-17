import { NextRequest, NextResponse } from "next/server";
import { ACCESS_COOKIE } from "@/lib/session-cookies";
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

function stripHopByHopHeaders(h: Headers): Headers {
  const out = new Headers(h);
  out.delete("host");
  out.delete("connection");
  out.delete("content-length");
  // Never forward browser Cookie jar to Nest — only inject Bearer from our cookies.
  out.delete("cookie");
  // Session CSRF header is for Next only — do not forward to Nest.
  out.delete("x-divehub-session");
  return out;
}

async function proxy(
  req: NextRequest,
  pathSegments: string[],
  method: string,
): Promise<NextResponse> {
  if (
    !["GET", "HEAD", "OPTIONS"].includes(method) &&
    !requireSessionMutation(req)
  ) {
    return NextResponse.json({ message: "Forbidden" }, { status: 403 });
  }

  const base = backendOrigin();
  const sub = pathSegments.length ? pathSegments.join("/") : "";
  const url = `${base}/api/${sub}${req.nextUrl.search}`;

  const headers = stripHopByHopHeaders(req.headers);
  // Prefer httpOnly session cookie over any client-supplied Authorization (XSS-safe).
  const cookieAccess = req.cookies.get(ACCESS_COOKIE)?.value?.trim();
  if (cookieAccess) {
    headers.set("Authorization", `Bearer ${cookieAccess}`);
  } else {
    const auth = req.headers.get("authorization");
    if (auth) headers.set("Authorization", auth);
  }

  let body: ArrayBuffer | undefined;
  if (!["GET", "HEAD"].includes(method)) {
    const buf = await req.arrayBuffer();
    body = buf.byteLength ? buf : undefined;
  }

  try {
    const res = await fetch(url, {
      method,
      headers,
      body: body as BodyInit | undefined,
      cache: "no-store",
    });
    const buf = await res.arrayBuffer();
    const outHeaders = new Headers(res.headers);
    outHeaders.delete("content-encoding");
    outHeaders.delete("content-length");
    return new NextResponse(buf, {
      status: res.status,
      statusText: res.statusText,
      headers: outHeaders,
    });
  } catch (err) {
    console.error("api-proxy upstream failed", base, err);
    return NextResponse.json(
      {
        statusCode: 502,
        message: "Сервер сейчас не отвечает. Попробуйте чуть позже.",
      },
      { status: 502 },
    );
  }
}

type Ctx = { params: Promise<{ path?: string[] }> };

export async function GET(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "GET");
}

export async function POST(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "POST");
}

export async function PUT(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "PUT");
}

export async function PATCH(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "PATCH");
}

export async function DELETE(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "DELETE");
}

export async function OPTIONS(req: NextRequest, ctx: Ctx) {
  const { path = [] } = await ctx.params;
  return proxy(req, path, "OPTIONS");
}
