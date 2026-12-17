"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type Flag = {
  id?: string;
  key: string;
  enabled: boolean;
  description?: string | null;
};

export function FeatureFlagsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Flag[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyKey, setBusyKey] = useState<string | null>(null);
  const [newKey, setNewKey] = useState("");
  const [newDesc, setNewDesc] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Flag[] | { items?: Flag[] }>("/admin/feature-flags");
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

  async function upsert(flag: { key: string; enabled: boolean; description?: string }) {
    const reason = window.prompt(
      t.flagToggle(flag.enabled, flag.key),
    );
    if (!reason || reason.trim().length < 3) return;
    setBusyKey(flag.key);
    const res = await apiRequest("/admin/feature-flags", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        key: flag.key,
        enabled: flag.enabled,
        description: flag.description,
        reason: reason.trim(),
      }),
    });
    setBusyKey(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load();
  }

  return (
    <div className="space-y-6">
      <form
        className="flex max-w-xl flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          const key = newKey.trim();
          if (!key) return;
          void upsert({ key, enabled: true, description: newDesc.trim() || undefined }).then(
            () => {
              setNewKey("");
              setNewDesc("");
            },
          );
        }}
      >
        <input
          className="min-w-[140px] flex-1 rounded border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100"
          placeholder="flag.key"
          value={newKey}
          onChange={(e) => setNewKey(e.target.value)}
          required
        />
        <input
          className="min-w-[140px] flex-1 rounded border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100"
          placeholder={t.descriptionPlaceholder}
          value={newDesc}
          onChange={(e) => setNewDesc(e.target.value)}
        />
        <button
          type="submit"
          className="rounded bg-sky-700 px-3 py-2 text-sm font-medium text-white hover:bg-sky-600"
        >
          {t.createEnable}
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
          {items.map((f) => (
            <li
              key={f.key}
              className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <div>
                <p className="font-medium">{f.key}</p>
                {f.description ? (
                  <p className="text-xs text-zinc-500">{f.description}</p>
                ) : null}
              </div>
              <button
                type="button"
                disabled={busyKey === f.key}
                onClick={() =>
                  void upsert({
                    key: f.key,
                    enabled: !f.enabled,
                    description: f.description ?? undefined,
                  })
                }
                className={`rounded px-3 py-1 text-xs font-semibold disabled:opacity-50 ${
                  f.enabled
                    ? "bg-emerald-800 text-emerald-100"
                    : "bg-zinc-700 text-zinc-200"
                }`}
              >
                {f.enabled ? t.statusEnabled : t.statusDisabled}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
