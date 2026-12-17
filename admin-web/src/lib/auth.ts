import { canAccessAdminPanel } from "@/lib/admin-roles";

export type StoredAdminUser = {
  id: string;
  email: string;
  role: string;
  firstName?: string;
  lastName?: string;
};

const USER_KEY = "divehub_admin_user";
/** Legacy keys — wiped on set/clear so JWTs leave localStorage. */
const LEGACY_TOKEN_KEY = "divehub_admin_token";
const LEGACY_REFRESH_KEY = "divehub_admin_refresh";

export { canAccessAdminPanel };

function wipeLegacyTokens(): void {
  if (typeof window === "undefined") return;
  localStorage.removeItem(LEGACY_TOKEN_KEY);
  localStorage.removeItem(LEGACY_REFRESH_KEY);
}

/**
 * True when a session cookie likely exists (user profile cached) or legacy token remains.
 * Prefer `probeSession()` for authoritative checks.
 */
export function getToken(): string | null {
  if (typeof window === "undefined") return null;
  const legacy = localStorage.getItem(LEGACY_TOKEN_KEY);
  if (legacy) return legacy;
  // Sentinel: httpOnly cookie holds the real JWT; non-empty means "treat as signed-in".
  if (getStoredUser()) return "cookie";
  return null;
}

/** @deprecated Refresh lives in httpOnly cookie — always null for new sessions. */
export function getRefreshToken(): string | null {
  if (typeof window === "undefined") return null;
  return localStorage.getItem(LEGACY_REFRESH_KEY);
}

export function getStoredUser(): StoredAdminUser | null {
  if (typeof window === "undefined") return null;
  const raw = localStorage.getItem(USER_KEY);
  if (!raw) return null;
  try {
    return JSON.parse(raw) as StoredAdminUser;
  } catch {
    return null;
  }
}

export async function probeSession(): Promise<boolean> {
  if (typeof window === "undefined") return false;
  // One-time migrate: move legacy localStorage JWTs into httpOnly cookies.
  const legacyAccess = localStorage.getItem(LEGACY_TOKEN_KEY);
  if (legacyAccess) {
    const legacyRefresh = localStorage.getItem(LEGACY_REFRESH_KEY);
    const user = getStoredUser();
    if (user) {
      await setSession(legacyAccess, user, legacyRefresh);
    } else {
      wipeLegacyTokens();
      await fetch("/api/auth/session", {
        method: "POST",
        credentials: "same-origin",
        headers: {
          "Content-Type": "application/json",
          "x-divehub-session": "1",
        },
        body: JSON.stringify({
          accessToken: legacyAccess,
          refreshToken: legacyRefresh,
        }),
      });
      wipeLegacyTokens();
    }
  }
  try {
    const res = await fetch("/api/auth/session", {
      method: "GET",
      credentials: "same-origin",
      cache: "no-store",
    });
    if (!res.ok) return false;
    const body = (await res.json()) as {
      authenticated?: boolean;
      hasAccess?: boolean;
      hasRefresh?: boolean;
      role?: string | null;
    };
    if (!body.authenticated) return false;
    // Access expired but refresh present — rotate before unlocking the panel.
    if (!body.hasAccess && body.hasRefresh) {
      const refreshed = await fetch("/api/auth/refresh", {
        method: "POST",
        credentials: "same-origin",
        cache: "no-store",
        headers: { "x-divehub-session": "1" },
      });
      if (!refreshed.ok) {
        await clearSession();
        return false;
      }
    }
    if (body.role && !canAccessAdminPanel(body.role)) {
      await clearSession();
      return false;
    }
    return true;
  } catch {
    // Network error probing session — do not trust localStorage profile alone.
    return false;
  }
}

export async function setSession(
  accessToken: string,
  user: StoredAdminUser,
  refreshToken?: string | null,
): Promise<void> {
  wipeLegacyTokens();
  localStorage.setItem(USER_KEY, JSON.stringify(user));
  await fetch("/api/auth/session", {
    method: "POST",
    credentials: "same-origin",
    headers: {
      "Content-Type": "application/json",
      "x-divehub-session": "1",
    },
    body: JSON.stringify({
      accessToken,
      refreshToken: refreshToken ?? null,
    }),
  });
}

/** Kept for older call sites — tokens already in cookies; no-op on localStorage JWTs. */
export function applyRefreshedTokens(_payload: {
  accessToken: string;
  refreshToken?: string;
}): void {
  wipeLegacyTokens();
}

export async function clearSession(): Promise<void> {
  wipeLegacyTokens();
  if (typeof window !== "undefined") {
    localStorage.removeItem(USER_KEY);
  }
  try {
    // Revoke Nest refresh tip, then drop cookies.
    await fetch("/api/auth/logout", {
      method: "POST",
      credentials: "same-origin",
      headers: {
        "Content-Type": "application/json",
        "x-divehub-session": "1",
      },
      body: JSON.stringify({}),
    });
  } catch {
    // ignore
  }
  try {
    await fetch("/api/auth/session", {
      method: "DELETE",
      credentials: "same-origin",
      headers: { "x-divehub-session": "1" },
    });
  } catch {
    // ignore
  }
}
