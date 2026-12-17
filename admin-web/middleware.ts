import type { NextRequest } from "next/server";
import { NextResponse } from "next/server";
import { ACCESS_COOKIE, REFRESH_COOKIE } from "@/lib/session-cookies";
import { ADMIN_LOGIN_PATH } from "@/lib/adminLoginPath";
import { isPanelPath } from "@/lib/panel-paths";

/**
 * Не кэшировать HTML-документы в браузере/CDN: после деплоя иначе часто остаётся старая оболочка
 * со ссылками на несуществующие чанки → «белый экран».
 * Статика `/_next/static/*` не трогаем.
 *
 * Panel routes (App Router group `(panel)`) require a session cookie; without one,
 * redirect to the staff login. Public landing/legal/download stay open.
 */

export function middleware(request: NextRequest) {
  const p = request.nextUrl.pathname;

  if (
    request.method === "GET" &&
    isPanelPath(p) &&
    !request.cookies.get(ACCESS_COOKIE)?.value &&
    !request.cookies.get(REFRESH_COOKIE)?.value
  ) {
    const login = new URL(ADMIN_LOGIN_PATH, request.url);
    login.searchParams.set("next", p);
    return NextResponse.redirect(login);
  }

  const res = NextResponse.next();
  if (request.method !== "GET") return res;
  if (p.startsWith("/_next/static") || p.startsWith("/_next/image")) return res;
  if (/\.(ico|png|jpg|jpeg|gif|svg|webp|txt|xml|json|woff2?)$/i.test(p)) return res;
  res.headers.set(
    "Cache-Control",
    "no-store, no-cache, must-revalidate, max-age=0",
  );
  res.headers.set("Pragma", "no-cache");
  return res;
}

export const config = {
  matcher: ["/((?!_next/static|_next/image).*)"],
};
