import { readFile } from "node:fs/promises";
import { join } from "node:path";
import { NextRequest } from "next/server";

/** Same resolution as `api-proxy/[...path]/route.ts` — must match for diagnostics. */
function backendOrigin(): string {
  const raw =
    process.env.BACKEND_URL ||
    process.env.NEXT_PUBLIC_API_URL ||
    "https://api.dive-hub.ru";
  return raw.replace(/\/$/, "");
}

function isAuthorized(req: NextRequest): boolean {
  const token = process.env.DEPLOY_INFO_TOKEN?.trim();
  if (!token) {
    // Opt-in only: without DEPLOY_INFO_TOKEN the route stays closed in all envs.
    return false;
  }
  const header = req.headers.get("x-deploy-info-token")?.trim();
  const bearer = req.headers.get("authorization")?.replace(/^Bearer\s+/i, "").trim();
  return header === token || bearer === token;
}

/**
 * Диагностика деплоя — только с `DEPLOY_INFO_TOKEN` (header `x-deploy-info-token`
 * или `Authorization: Bearer …`). Без токена отвечает 404, чтобы не светить cwd / backend URL.
 */
export async function GET(req: NextRequest) {
  if (!isAuthorized(req)) {
    return new Response(null, { status: 404 });
  }

  let buildId = "unknown";
  try {
    buildId = (await readFile(join(process.cwd(), ".next", "BUILD_ID"), "utf8")).trim();
  } catch {
    // dev or missing .next
  }

  const resolvedOrigin = backendOrigin();
  let backendProbe: {
    resolvedOrigin: string;
    healthStatus: number | null;
    adminDiveSiteContributionsListStatus: number | null;
    supportChatNoAuthStatus: number | null;
    fetchError: string | null;
  } = {
    resolvedOrigin,
    healthStatus: null,
    adminDiveSiteContributionsListStatus: null,
    supportChatNoAuthStatus: null,
    fetchError: null,
  };

  try {
    const [healthRes, listRes, chatRes] = await Promise.all([
      fetch(`${resolvedOrigin}/api/health`, { cache: "no-store" }),
      fetch(`${resolvedOrigin}/api/admin/dive-site-contributions`, { cache: "no-store" }),
      fetch(
        `${resolvedOrigin}/api/admin/dive-site-contributions/support-chat?contributionId=00000000-0000-0000-0000-000000000000`,
        { cache: "no-store" },
      ),
    ]);
    backendProbe = {
      ...backendProbe,
      healthStatus: healthRes.status,
      adminDiveSiteContributionsListStatus: listRes.status,
      supportChatNoAuthStatus: chatRes.status,
    };
  } catch (e) {
    backendProbe.fetchError = e instanceof Error ? e.message : String(e);
  }

  return Response.json({
    ok: true,
    cwd: process.cwd(),
    buildId,
    node: process.version,
    gitSha: process.env.NEXT_PUBLIC_GIT_SHA ?? null,
    envBackendUrl: process.env.BACKEND_URL ?? null,
    envNextPublicApiUrl: process.env.NEXT_PUBLIC_API_URL ?? null,
    backendProbe,
  });
}
