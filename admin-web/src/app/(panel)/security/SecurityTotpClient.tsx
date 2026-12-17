"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { adminToolsCopy } from "@/lib/admin-tools-copy";
import {
  apiAdminTotpConfirm,
  apiAdminTotpDisable,
  apiAdminTotpSetup,
  apiGetMe,
} from "@/lib/api";

export function SecurityTotpClient() {
  const { lang } = usePublicLocale();
  const t = adminToolsCopy(lang);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [enrolled, setEnrolled] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [okMsg, setOkMsg] = useState<string | null>(null);

  const [setupSecret, setSetupSecret] = useState<string | null>(null);
  const [setupUrl, setSetupUrl] = useState<string | null>(null);
  const [confirmCode, setConfirmCode] = useState("");

  const [disablePassword, setDisablePassword] = useState("");
  const [disableCode, setDisableCode] = useState("");

  const refresh = useCallback(async () => {
    setLoading(true);
    setError(null);
    const res = await apiGetMe();
    setLoading(false);
    if (!res.ok || !res.data) {
      setError(res.errorMessage ?? t.loadProfileError);
      return;
    }
    setEnrolled(Boolean(res.data.adminTotpEnabled));
  }, [t]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  async function startSetup() {
    setBusy(true);
    setError(null);
    setOkMsg(null);
    const res = await apiAdminTotpSetup();
    setBusy(false);
    if (!res.ok || !res.data) {
      setError(res.errorMessage ?? t.startError);
      return;
    }
    setSetupSecret(res.data.secret);
    setSetupUrl(res.data.otpauthUrl);
    setConfirmCode("");
  }

  async function confirmSetup(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setOkMsg(null);
    const res = await apiAdminTotpConfirm(confirmCode.trim());
    setBusy(false);
    if (!res.ok) {
      setError(res.errorMessage ?? t.confirmError);
      return;
    }
    setSetupSecret(null);
    setSetupUrl(null);
    setConfirmCode("");
    setOkMsg(t.enabledOk);
    await refresh();
  }

  async function disableTotp(e: React.FormEvent) {
    e.preventDefault();
    setBusy(true);
    setError(null);
    setOkMsg(null);
    const code = disableCode.trim();
    // When enrolled, API requires password + current TOTP code.
    if (enrolled && !code) {
      setBusy(false);
      setError(t.needCode);
      return;
    }
    const res = await apiAdminTotpDisable(
      disablePassword,
      enrolled ? code : undefined,
    );
    setBusy(false);
    if (!res.ok) {
      setError(res.errorMessage ?? t.disableError);
      return;
    }
    setDisablePassword("");
    setDisableCode("");
    setOkMsg(t.disabledOk);
    await refresh();
  }

  return (
    <div className="mx-auto max-w-xl space-y-6">
      <div>
        <h1 className="text-xl font-semibold text-white">{t.securityTitle}</h1>
        <p className="mt-1 text-sm text-zinc-400">{t.securityIntro}</p>
      </div>

      {loading ? (
        <PanelBusy />
      ) : (
        <p className="text-sm text-zinc-300">
          {t.status}{" "}
          <span
            className={
              enrolled ? "font-medium text-emerald-400" : "font-medium text-amber-400"
            }
          >
            {enrolled ? t.on : t.off}
          </span>
        </p>
      )}

      {error && (
        <p className="rounded-md border border-red-900/60 bg-red-950/40 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      )}
      {okMsg && (
        <p className="rounded-md border border-emerald-900/60 bg-emerald-950/40 px-3 py-2 text-sm text-emerald-200">
          {okMsg}
        </p>
      )}

      {!loading && !enrolled && (
        <section className="space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4">
          <h2 className="text-sm font-semibold text-zinc-100">{t.enableTitle}</h2>
          {!setupSecret ? (
            <button
              type="button"
              onClick={() => void startSetup()}
              disabled={busy}
              className="rounded-md bg-sky-600 px-4 py-2 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
            >
              {busy ? "…" : t.startSetup}
            </button>
          ) : (
            <form onSubmit={(e) => void confirmSetup(e)} className="space-y-3">
              <p className="text-xs text-zinc-400">
                {t.setupHint}
              </p>
              {setupUrl && (
                <p className="break-all rounded bg-zinc-950/80 px-2 py-1 font-mono text-[11px] text-zinc-400">
                  {setupUrl}
                </p>
              )}
              <p className="font-mono text-sm text-zinc-200">
                {t.secret} <span className="select-all">{setupSecret}</span>
              </p>
              <label className="block text-sm text-zinc-300">
                {t.confirmCode}
                <input
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  value={confirmCode}
                  onChange={(e) => setConfirmCode(e.target.value)}
                  className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm"
                  required
                />
              </label>
              <button
                type="submit"
                disabled={busy || confirmCode.trim().length < 6}
                className="rounded-md bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-500 disabled:opacity-50"
              >
                {busy ? "…" : t.confirmEnable}
              </button>
            </form>
          )}
        </section>
      )}

      {!loading && enrolled && (
        <section className="space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4">
          <h2 className="text-sm font-semibold text-zinc-100">{t.disableTitle}</h2>
          <p className="text-xs text-zinc-400">{t.disableHint}</p>
          <form onSubmit={(e) => void disableTotp(e)} className="space-y-3">
            <label className="block text-sm text-zinc-300">
              {t.password}
              <input
                type="password"
                autoComplete="current-password"
                value={disablePassword}
                onChange={(e) => setDisablePassword(e.target.value)}
                className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm"
                required
              />
            </label>
            <label className="block text-sm text-zinc-300">
              {t.totpCode}
              <input
                inputMode="numeric"
                autoComplete="one-time-code"
                value={disableCode}
                onChange={(e) => setDisableCode(e.target.value)}
                className="mt-1 w-full rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm"
                required
                minLength={6}
              />
            </label>
            <button
              type="submit"
              disabled={
                busy ||
                !disablePassword ||
                disableCode.trim().length < 6
              }
              className="rounded-md border border-red-700/70 bg-red-950/50 px-4 py-2 text-sm font-medium text-red-100 hover:bg-red-900/50 disabled:opacity-50"
            >
              {busy ? "…" : t.disable}
            </button>
          </form>
        </section>
      )}
    </div>
  );
}
