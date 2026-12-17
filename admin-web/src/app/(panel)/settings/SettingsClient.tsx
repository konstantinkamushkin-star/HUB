"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type Setting = {
  key: string;
  value?: Record<string, unknown> | null;
  isSensitive?: boolean;
};

export function SettingsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Setting[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [key, setKey] = useState("");
  const [jsonValue, setJsonValue] = useState('{"enabled":true}');
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Setting[] | { items?: Setting[] }>(
      "/admin/system-settings",
    );
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
    } else {
      const data = res.data;
      setItems(
        Array.isArray(data) ? data : Array.isArray(data?.items) ? data.items : [],
      );
      setError(null);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    let value: Record<string, unknown>;
    try {
      value = JSON.parse(jsonValue) as Record<string, unknown>;
      if (!value || typeof value !== "object" || Array.isArray(value)) {
        throw new Error("value must be a JSON object");
      }
    } catch {
      setError(t.jsonObject);
      return;
    }
    const reason = window.prompt(t.settingReason);
    if (!reason || reason.trim().length < 3) return;
    setBusy(true);
    const res = await apiRequest("/admin/system-settings", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        key: key.trim(),
        value,
        reason: reason.trim(),
      }),
    });
    setBusy(false);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setKey("");
    setJsonValue('{"enabled":true}');
    await load();
  }

  const field =
    "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 font-mono";

  return (
    <div className="space-y-6">
      <form onSubmit={onSubmit} className="max-w-xl space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4">
        <label className="block text-sm text-zinc-300">
          {t.keyLabel}
          <input className={field} value={key} onChange={(e) => setKey(e.target.value)} required minLength={2} />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.valueJsonLabel}
          <textarea
            className={field}
            rows={4}
            value={jsonValue}
            onChange={(e) => setJsonValue(e.target.value)}
            required
          />
        </label>
        <button
          type="submit"
          disabled={busy}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          <PanelText name="save" />
        </button>
      </form>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <PanelBusy />
      ) : (
        <ul className="space-y-2">
          {items.map((s) => (
            <li
              key={s.key}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <p className="font-medium">
                {s.key}
                {s.isSensitive ? (
                  <span className="ml-2 text-xs text-amber-400">{t.sensitiveBadge}</span>
                ) : null}
              </p>
              <pre className="mt-1 overflow-auto text-xs text-zinc-400">
                {s.isSensitive
                  ? t.redactedValue
                  : JSON.stringify(s.value ?? {}, null, 2)}
              </pre>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
