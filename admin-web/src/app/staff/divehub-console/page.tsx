"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { BrandLogo } from "@/components/BrandLogo";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { panelCopy } from "@/lib/panel-copy";
import { isPublicLang, PUBLIC_LANG_LABELS, PUBLIC_LANGS } from "@/lib/public-copy";
import {
  apiAdminTotpEnrollConfirm,
  apiAdminTotpEnrollSetup,
  apiLogin,
  apiVerifyAdmin2fa,
} from "@/lib/api";
import {
  canAccessAdminPanel,
  probeSession,
  setSession,
  type StoredAdminUser,
} from "@/lib/auth";

type Step = "password" | "totp" | "enroll";

export default function AdminConsoleLoginPage() {
  const router = useRouter();
  const { lang, setLang } = usePublicLocale();
  const t = panelCopy(lang);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [totpCode, setTotpCode] = useState("");
  const [preAuthToken, setPreAuthToken] = useState<string | null>(null);
  const [enrollToken, setEnrollToken] = useState<string | null>(null);
  const [otpauthUrl, setOtpauthUrl] = useState<string | null>(null);
  const [enrollSecret, setEnrollSecret] = useState<string | null>(null);
  const [step, setStep] = useState<Step>("password");
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    let cancelled = false;
    void probeSession().then((ok) => {
      if (!cancelled && ok) router.replace("/dashboard");
    });
    return () => {
      cancelled = true;
    };
  }, [router]);

  async function finishSession(
    accessToken: string,
    refreshToken: string | undefined,
    u: StoredAdminUser,
  ) {
    if (!canAccessAdminPanel(u.role)) {
      setError(t.noAdminRole);
      setPreAuthToken(null);
      setEnrollToken(null);
      setStep("password");
      return;
    }
    const stored: StoredAdminUser = {
      id: u.id,
      email: u.email,
      role: u.role,
      firstName: u.firstName,
      lastName: u.lastName,
    };
    await setSession(accessToken, stored, refreshToken);
    router.replace("/dashboard");
  }

  function resetToPassword() {
    setPreAuthToken(null);
    setEnrollToken(null);
    setOtpauthUrl(null);
    setEnrollSecret(null);
    setTotpCode("");
    setStep("password");
    setError(null);
  }

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setLoading(true);

    if (step === "totp" && preAuthToken) {
      const res = await apiVerifyAdmin2fa(preAuthToken, totpCode.trim());
      setLoading(false);
      if (!res.ok || !res.data?.accessToken || !res.data.user) {
        setError(res.errorMessage ?? t.badTotp);
        return;
      }
      await finishSession(res.data.accessToken, res.data.refreshToken, res.data.user);
      return;
    }

    if (step === "enroll" && enrollToken) {
      const res = await apiAdminTotpEnrollConfirm(enrollToken, totpCode.trim());
      setLoading(false);
      if (!res.ok || !res.data?.accessToken || !res.data.user) {
        setError(res.errorMessage ?? t.badEnroll);
        return;
      }
      await finishSession(res.data.accessToken, res.data.refreshToken, res.data.user);
      return;
    }

    const res = await apiLogin(email.trim(), password);
    setLoading(false);
    if (!res.ok || !res.data?.user) {
      setError(res.errorMessage ?? t.loginFailed);
      return;
    }

    if (res.data.requiresTwoFactor && res.data.preAuthToken) {
      setPreAuthToken(res.data.preAuthToken);
      setTotpCode("");
      setStep("totp");
      return;
    }

    if (res.data.requiresTotpEnrollment && res.data.enrollToken) {
      setLoading(true);
      const setup = await apiAdminTotpEnrollSetup(res.data.enrollToken);
      setLoading(false);
      if (!setup.ok || !setup.data?.secret) {
        setError(
          setup.errorMessage ??
            t.enrollFailed,
        );
        return;
      }
      setEnrollToken(res.data.enrollToken);
      setEnrollSecret(setup.data.secret);
      setOtpauthUrl(setup.data.otpauthUrl ?? null);
      setTotpCode("");
      setStep("enroll");
      return;
    }

    if (!res.data.accessToken) {
      setError(res.errorMessage ?? t.loginFailed);
      return;
    }

    await finishSession(res.data.accessToken, res.data.refreshToken, res.data.user);
  }

  const subtitle =
    step === "totp"
      ? t.totpSubtitle
      : step === "enroll"
        ? t.enrollSubtitle
        : t.loginSubtitle;

  return (
    <div
      className="flex min-h-screen flex-col items-center justify-center bg-zinc-950 px-4"
      style={{
        minHeight: "100vh",
        backgroundColor: "#09090b",
        fontFamily: "system-ui, sans-serif",
      }}
    >
      <div className="w-full max-w-sm rounded-xl border border-zinc-800 bg-zinc-900/60 p-8 shadow-xl">
        <div className="flex flex-col items-center gap-3">
          <BrandLogo variant="mark" className="h-14 w-14" maskedMark />
          <div className="rounded-xl bg-white px-4 py-2">
            <BrandLogo variant="wordmark" className="h-8 w-auto max-w-[200px]" />
          </div>
        </div>
        <h1 className="mt-4 text-center text-lg font-semibold text-white">
          {t.loginTitle}
        </h1>
        <p className="mt-1 text-center text-xs text-zinc-500">{subtitle}</p>
        <div className="mt-3 flex justify-center">
          <label className="sr-only" htmlFor="admin-login-lang">
            {t.langLabel}
          </label>
          <select
            id="admin-login-lang"
            value={lang}
            onChange={(event) => {
              if (isPublicLang(event.target.value)) setLang(event.target.value);
            }}
            className="rounded-md border border-zinc-700 bg-zinc-900 px-2 py-1 text-xs text-zinc-200"
          >
            {PUBLIC_LANGS.map((code) => (
              <option key={code} value={code}>
                {PUBLIC_LANG_LABELS[code]}
              </option>
            ))}
          </select>
        </div>
        <form onSubmit={onSubmit} className="mt-6 space-y-4">
          {step === "password" ? (
            <>
              <div>
                <label className="block text-xs font-medium text-zinc-400">
                  {t.email}
                </label>
                <input
                  type="email"
                  autoComplete="username"
                  value={email}
                  onChange={(e) => setEmail(e.target.value)}
                  required
                  className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
                />
              </div>
              <div>
                <label className="block text-xs font-medium text-zinc-400">
                  {t.password}
                </label>
                <input
                  type="password"
                  autoComplete="current-password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  required
                  className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
                />
              </div>
            </>
          ) : (
            <div>
              {step === "enroll" && enrollSecret ? (
                <div className="mb-3 rounded-md border border-zinc-700 bg-zinc-950/80 p-3 text-xs text-zinc-300">
                  <p className="font-medium text-zinc-200">{t.secretTitle}</p>
                  <p className="mt-1 break-all font-mono text-[11px] text-sky-300">
                    {enrollSecret}
                  </p>
                  {otpauthUrl ? (
                    <p className="mt-2 break-all text-[10px] text-zinc-500">
                      {otpauthUrl}
                    </p>
                  ) : null}
                </div>
              ) : null}
              <label className="block text-xs font-medium text-zinc-400">
                {t.totpCode}
              </label>
              <input
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                pattern="[0-9]*"
                maxLength={8}
                value={totpCode}
                onChange={(e) => setTotpCode(e.target.value.replace(/\s/g, ""))}
                required
                className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
              />
              <button
                type="button"
                className="mt-2 text-xs text-zinc-500 hover:text-zinc-300"
                onClick={resetToPassword}
              >
                ← {t.backToPassword}
              </button>
            </div>
          )}
          {error ? (
            <p className="text-sm text-red-400" role="alert">
              {error}
            </p>
          ) : null}
          <button
            type="submit"
            disabled={loading}
            className="w-full rounded-md bg-sky-600 py-2.5 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
          >
            {loading
              ? t.signingIn
              : step === "totp" || step === "enroll"
                ? t.confirm
                : t.signIn}
          </button>
        </form>
        <p className="mt-4 text-center text-xs text-zinc-500">
          {t.needBusiness}{" "}
          <Link href="/register-business" className="text-sky-500 hover:text-sky-400">
            {t.registerForm}
          </Link>
        </p>
        <p className="mt-3 flex flex-wrap items-center justify-center gap-x-3 gap-y-1 text-center text-xs text-zinc-500">
          <Link href="/privacy" className="text-zinc-400 hover:text-zinc-200">
            {t.privacy}
          </Link>
          <span aria-hidden className="text-zinc-700">
            ·
          </span>
          <Link href="/agreement" className="text-zinc-400 hover:text-zinc-200">
            {t.agreement}
          </Link>
        </p>
      </div>
    </div>
  );
}
