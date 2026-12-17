import { ADMIN_LOGIN_PATH } from "./adminLoginPath";
import { getApiBaseUrl } from "./config";
import {
  clearSession,
  getToken,
  type StoredAdminUser,
} from "./auth";

export type ApiResult<T = unknown> = {
  ok: boolean;
  status: number;
  data: T | null;
  errorMessage: string | null;
};

function publicLang(): string {
  if (typeof window === "undefined") return "ru";
  return localStorage.getItem("divehub_public_lang") || "ru";
}

function offlineMessage(): string {
  switch (publicLang()) {
    case "en":
      return "No internet connection. Check the network and try again.";
    case "es":
      return "No hay conexión a internet. Comprueba la red e inténtalo de nuevo.";
    case "de":
      return "Keine Internetverbindung. Prüfe das Netz und versuche es erneut.";
    case "fr":
      return "Pas de connexion internet. Vérifiez le réseau et réessayez.";
    case "zh":
      return "没有网络连接。请检查网络后再试。";
    case "ar":
      return "لا يوجد اتصال بالإنترنت. تحقق من الشبكة وحاول مرة أخرى.";
    default:
      return "Нет подключения к интернету. Проверьте сеть и попробуйте снова.";
  }
}

function serverDownMessage(): string {
  switch (publicLang()) {
    case "en":
      return "The server is not responding. Try again in a moment.";
    case "es":
      return "El servidor no responde. Inténtalo de nuevo en un momento.";
    case "de":
      return "Der Server antwortet nicht. Versuche es gleich noch einmal.";
    case "fr":
      return "Le serveur ne répond pas. Réessayez dans un instant.";
    case "zh":
      return "服务器没有响应。请稍后再试。";
    case "ar":
      return "الخادم لا يستجيب. أعد المحاولة بعد قليل.";
    default:
      return "Сервер сейчас не отвечает. Попробуйте чуть позже.";
  }
}

const API_PHRASES = {
  badCredentials: {
    ru: "Неверный email или пароль",
    en: "Wrong email or password",
    es: "Correo o contraseña incorrectos",
    de: "E-Mail oder Passwort ist falsch",
    fr: "E-mail ou mot de passe incorrect",
    zh: "邮箱或密码不正确",
    ar: "البريد أو كلمة المرور غير صحيحة",
  },
  signIn: {
    ru: "Нужно войти в систему",
    en: "Sign in to continue",
    es: "Inicia sesión para continuar",
    de: "Melde dich an, um fortzufahren",
    fr: "Connectez-vous pour continuer",
    zh: "请先登录",
    ar: "سجّل الدخول للمتابعة",
  },
  forbidden: {
    ru: "Недостаточно прав для этого действия",
    en: "You do not have permission for this",
    es: "No tienes permiso para esto",
    de: "Du hast keine Berechtigung dafür",
    fr: "Vous n’avez pas le droit de faire cela",
    zh: "你没有权限执行此操作",
    ar: "ليست لديك صلاحية لهذا الإجراء",
  },
  notFound: {
    ru: "Данные не найдены",
    en: "Nothing was found",
    es: "No se encontró nada",
    de: "Nichts gefunden",
    fr: "Rien n’a été trouvé",
    zh: "没有找到数据",
    ar: "لم يُعثر على بيانات",
  },
  tooMany: {
    ru: "Слишком много запросов. Подождите немного и повторите.",
    en: "Too many requests. Wait a moment and try again.",
    es: "Demasiadas solicitudes. Espera un momento e inténtalo de nuevo.",
    de: "Zu viele Anfragen. Warte kurz und versuche es erneut.",
    fr: "Trop de demandes. Patientez un instant et réessayez.",
    zh: "请求过多。请稍等后再试。",
    ar: "طلبات كثيرة. انتظر قليلاً ثم أعد المحاولة.",
  },
  badRequest: {
    ru: "Некорректный запрос",
    en: "The request could not be completed",
    es: "No se pudo completar la solicitud",
    de: "Die Anfrage konnte nicht ausgeführt werden",
    fr: "La demande n’a pas pu aboutir",
    zh: "无法完成此请求",
    ar: "تعذر إكمال الطلب",
  },
  conflict: {
    ru: "Конфликт данных. Обновите страницу и попробуйте снова.",
    en: "The data changed. Refresh the page and try again.",
    es: "Los datos cambiaron. Actualiza la página e inténtalo de nuevo.",
    de: "Die Daten haben sich geändert. Lade die Seite neu und versuche es erneut.",
    fr: "Les données ont changé. Actualisez la page et réessayez.",
    zh: "数据已变化。请刷新页面后再试。",
    ar: "تغيّرت البيانات. حدّث الصفحة وحاول مرة أخرى.",
  },
  serverError: {
    ru: "Ошибка на сервере. Попробуйте позже.",
    en: "Something went wrong on the server. Try again later.",
    es: "Algo falló en el servidor. Inténtalo más tarde.",
    de: "Auf dem Server ist ein Fehler aufgetreten. Versuche es später erneut.",
    fr: "Une erreur s’est produite sur le serveur. Réessayez plus tard.",
    zh: "服务器出错了。请稍后再试。",
    ar: "حدث خطأ في الخادم. حاول لاحقًا.",
  },
  failed: {
    ru: "Операция не выполнена",
    en: "The action did not go through",
    es: "La acción no se completó",
    de: "Die Aktion wurde nicht ausgeführt",
    fr: "L’action n’a pas abouti",
    zh: "操作没有完成",
    ar: "لم يكتمل الإجراء",
  },
  session: {
    ru: "Сессия истекла — войдите снова",
    en: "Your session expired. Sign in again.",
    es: "La sesión caducó. Vuelve a entrar.",
    de: "Die Sitzung ist abgelaufen. Melde dich erneut an.",
    fr: "La session a expiré. Reconnectez-vous.",
    zh: "登录已过期，请重新登录。",
    ar: "انتهت الجلسة. سجّل الدخول مرة أخرى.",
  },
  network: {
    ru: "Ошибка сети",
    en: "Network error",
    es: "Error de red",
    de: "Netzwerkfehler",
    fr: "Erreur réseau",
    zh: "网络错误",
    ar: "خطأ في الشبكة",
  },
} as const;

function phrase(key: keyof typeof API_PHRASES): string {
  const row = API_PHRASES[key];
  const lang = publicLang();
  if (lang in row) return row[lang as keyof typeof row];
  return row.ru;
}

/** Сообщение для человека: без кодов HTTP и без «(HTTP 401)» из Nest. */
function userFacingApiErrorMessage(status: number, raw: string | null): string {
  const stripHttp = (s: string) =>
    s
      .replace(/\s*\(HTTP\s*\d+\)\s*$/i, "")
      .replace(/^HTTP\s*\d+\s*[–—:\-]\s*/i, "")
      .trim();

  const cleaned = stripHttp((raw ?? "").trim());
  const lower = cleaned.toLowerCase();

  if (
    lower.includes("invalid email") ||
    lower.includes("invalid password") ||
    lower.includes("invalid credentials")
  ) {
    return phrase("badCredentials");
  }
  if (lower.includes("unauthorized") && cleaned.length < 80) {
    return phrase("signIn");
  }
  if (lower.includes("forbidden") || lower.includes("not allowed")) {
    return phrase("forbidden");
  }
  if (lower.includes("not found")) {
    return phrase("notFound");
  }
  if (lower.includes("too many requests") || lower.includes("throttl")) {
    return phrase("tooMany");
  }
  if (
    status === 502 ||
    lower.includes("npm run") ||
    lower.includes("start:dev")
  ) {
    return serverDownMessage();
  }

  if (cleaned.length > 0 && !/\bHTTP\s*\d+\b/i.test(cleaned)) {
    return cleaned;
  }

  if (status === 400) return phrase("badRequest");
  if (status === 401) return phrase("badCredentials");
  if (status === 403) return phrase("forbidden");
  if (status === 404) return phrase("notFound");
  if (status === 409) return phrase("conflict");
  if (status === 429) return phrase("tooMany");
  if (status >= 500) return phrase("serverError");
  if (status === 0) {
    return offlineMessage();
  }
  return phrase("failed");
}

function isLikelyNoInternet(err: unknown): boolean {
  if (!(err instanceof Error)) return false;
  const m = (err.message || "").toLowerCase();
  if (err.name === "TypeError") {
    return (
      m.includes("failed to fetch") ||
      m.includes("load failed") ||
      m.includes("networkerror") ||
      m.includes("fetch failed")
    );
  }
  return false;
}

/**
 * В браузере ходим на тот же origin (`/api-proxy/...`) — Next переписывает запрос на Nest.
 * Так Safari не делает cross-origin fetch на другой порт (меньше «Load failed» / CORS).
 */
function buildUrl(apiPath: string): string {
  const path = apiPath.startsWith("/") ? apiPath : `/${apiPath}`;
  const tail = path.startsWith("/") ? path.slice(1) : path;
  if (typeof window !== "undefined") {
    return `/api-proxy/${tail}`;
  }
  const base = getApiBaseUrl();
  return `${base}/api${path}`;
}

let refreshInFlight: Promise<boolean> | null = null;

async function tryRefreshAccessToken(): Promise<boolean> {
  if (typeof window === "undefined") return false;

  if (!refreshInFlight) {
    refreshInFlight = (async () => {
      try {
        // Server reads httpOnly refresh cookie and rotates both cookies.
        const res = await fetch("/api/auth/refresh", {
          method: "POST",
          credentials: "same-origin",
          cache: "no-store",
          headers: { "x-divehub-session": "1" },
        });
        if (!res.ok) {
          await clearSession();
          return false;
        }
        return true;
      } catch {
        await clearSession();
        return false;
      } finally {
        refreshInFlight = null;
      }
    })();
  }

  return refreshInFlight!;
}

function parseApiResult<T>(res: Response, text: string): ApiResult<T> {
  let data: T | null = null;
  if (text) {
    try {
      data = JSON.parse(text) as T;
    } catch {
      data = text as unknown as T;
    }
  }

  let errorMessage: string | null = null;
  if (!res.ok) {
    let raw: string | null = null;
    if (data && typeof data === "object" && "message" in data) {
      const m = (data as { message?: unknown }).message;
      raw =
        typeof m === "string"
          ? m
          : Array.isArray(m)
            ? m.join(", ")
            : res.statusText || null;
    } else if (typeof data === "string" && data.length > 0 && data.length < 500) {
      raw = data;
    } else {
      raw = res.statusText || null;
    }
    errorMessage = userFacingApiErrorMessage(res.status, raw);
  }

  return { ok: res.ok, status: res.status, data, errorMessage };
}

export async function apiRequest<T = unknown>(
  apiPath: string,
  init?: RequestInit,
  didTryRefresh = false,
): Promise<ApiResult<T>> {
  const headers = new Headers(init?.headers);
  const method = (init?.method || "GET").toUpperCase();
  // CSRF twin for mutating same-origin proxy calls (cookie Bearer inject).
  if (!["GET", "HEAD", "OPTIONS"].includes(method)) {
    headers.set("x-divehub-session", "1");
  }
  const token = getToken();
  const hadToken = Boolean(token);
  // Only send Authorization for legacy localStorage JWTs; cookie sessions
  // rely on credentials + api-proxy injecting Bearer from httpOnly cookie.
  if (token && token !== "cookie") {
    headers.set("Authorization", `Bearer ${token}`);
  }

  let res: Response;
  try {
    res = await fetch(buildUrl(apiPath), {
      ...init,
      headers,
      credentials: "same-origin",
    });
  } catch (e) {
    if (isLikelyNoInternet(e)) {
      return {
        ok: false,
        status: 0,
        data: null,
        errorMessage: offlineMessage(),
      };
    }
    const msg = e instanceof Error ? serverDownMessage() : phrase("network");
    return { ok: false, status: 0, data: null, errorMessage: msg };
  }

  const text = await res.text();

  if (
    res.status === 401 &&
    hadToken &&
    !didTryRefresh &&
    typeof window !== "undefined" &&
    apiPath !== "/auth/refresh" &&
    apiPath !== "/auth/login" &&
    apiPath !== "/auth/admin/login"
  ) {
    const okRefresh = await tryRefreshAccessToken();
    if (okRefresh) {
      return apiRequest<T>(apiPath, init, true);
    }
    await clearSession();
    window.location.assign(ADMIN_LOGIN_PATH);
    return {
      ok: false,
      status: 401,
      data: null,
      errorMessage: phrase("session"),
    };
  }

  return parseApiResult<T>(res, text);
}

export function apiGet<T = unknown>(apiPath: string): Promise<ApiResult<T>> {
  return apiRequest<T>(apiPath, { method: "GET" });
}

/**
 * Authenticated binary GET (proofs, exports). Uses the same Bearer + refresh
 * path as `apiRequest`, but returns a Blob instead of JSON.
 */
export async function apiFetchBlob(
  apiPath: string,
  didTryRefresh = false,
): Promise<ApiResult<Blob>> {
  const headers = new Headers();
  const token = getToken();
  const hadToken = Boolean(token);
  if (token && token !== "cookie") {
    headers.set("Authorization", `Bearer ${token}`);
  }

  let res: Response;
  try {
    res = await fetch(buildUrl(apiPath), {
      method: "GET",
      headers,
      credentials: "same-origin",
    });
  } catch (e) {
    if (isLikelyNoInternet(e)) {
      return {
        ok: false,
        status: 0,
        data: null,
        errorMessage: offlineMessage(),
      };
    }
    return {
      ok: false,
      status: 0,
      data: null,
      errorMessage: phrase("network"),
    };
  }

  if (
    res.status === 401 &&
    hadToken &&
    !didTryRefresh &&
    typeof window !== "undefined"
  ) {
    const okRefresh = await tryRefreshAccessToken();
    if (okRefresh) {
      return apiFetchBlob(apiPath, true);
    }
    await clearSession();
    window.location.assign(ADMIN_LOGIN_PATH);
    return {
      ok: false,
      status: 401,
      data: null,
      errorMessage: phrase("session"),
    };
  }

  if (!res.ok) {
    let raw: string | null = null;
    try {
      const text = await res.text();
      if (text) {
        try {
          const body = JSON.parse(text) as { message?: unknown };
          if (typeof body.message === "string") raw = body.message;
          else if (Array.isArray(body.message)) raw = body.message.join(", ");
        } catch {
          raw = text.length < 500 ? text : null;
        }
      }
    } catch {
      raw = res.statusText || null;
    }
    return {
      ok: false,
      status: res.status,
      data: null,
      errorMessage: userFacingApiErrorMessage(res.status, raw),
    };
  }

  const blob = await res.blob();
  return { ok: true, status: res.status, data: blob, errorMessage: null };
}

export type AuthLoginResponse = {
  requiresTwoFactor?: boolean;
  preAuthToken?: string;
  /** Staff must enroll TOTP before a session is minted. */
  requiresTotpEnrollment?: boolean;
  enrollToken?: string;
  accessToken?: string;
  refreshToken?: string;
  user: StoredAdminUser;
};

export async function apiLogin(email: string, password: string) {
  return apiRequest<AuthLoginResponse>("/auth/admin/login", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email, password }),
  });
}

export async function apiVerifyAdmin2fa(preAuthToken: string, code: string) {
  return apiRequest<{
    accessToken: string;
    refreshToken: string;
    user: StoredAdminUser;
  }>("/auth/admin/2fa/verify", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ preAuthToken, code }),
  });
}

export async function apiAdminTotpEnrollSetup(enrollToken: string) {
  return apiRequest<{ secret: string; otpauthUrl: string }>(
    "/auth/admin/totp/enroll/setup",
    {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ enrollToken }),
    },
  );
}

export async function apiAdminTotpEnrollConfirm(
  enrollToken: string,
  code: string,
) {
  return apiRequest<{
    accessToken: string;
    refreshToken: string;
    user: StoredAdminUser;
  }>("/auth/admin/totp/enroll/confirm", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ enrollToken, code }),
  });
}

/** Current staff profile (includes `adminTotpEnabled`). */
export async function apiGetMe() {
  return apiGet<{
    id: string;
    email: string;
    role: string;
    adminTotpEnabled?: boolean;
  }>("/auth/me");
}

export async function apiAdminTotpSetup() {
  return apiRequest<{ secret: string; otpauthUrl: string }>(
    "/auth/admin/totp/setup",
    { method: "POST" },
  );
}

export async function apiAdminTotpConfirm(code: string) {
  return apiRequest<{ enabled: boolean }>("/auth/admin/totp/confirm", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ code }),
  });
}

/**
 * Disable admin TOTP. When enrolled, API requires password + current code
 * (password alone must not drop 2FA).
 */
export async function apiAdminTotpDisable(password: string, code?: string) {
  return apiRequest<{ disabled: boolean }>("/auth/admin/totp/disable", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      password,
      ...(code?.trim() ? { code: code.trim() } : {}),
    }),
  });
}
