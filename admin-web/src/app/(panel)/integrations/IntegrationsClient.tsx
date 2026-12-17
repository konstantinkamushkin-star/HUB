"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type Integration = {
  id: string;
  key: string;
  displayName?: string | null;
  enabled?: boolean;
  config?: Record<string, unknown> | null;
  lastCheckStatus?: string | null;
};

export function IntegrationsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Integration[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [key, setKey] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [configJson, setConfigJson] = useState("{}");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Integration[] | { items?: Integration[] }>(
      "/admin/integrations",
    );
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
    } else {
      const data = res.data;
      const list = Array.isArray(data)
        ? data
        : Array.isArray(data?.items)
          ? data.items
          : [];
      setItems(list);
      setError(null);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function upsert(e: React.FormEvent) {
    e.preventDefault();
    let config: Record<string, unknown> = {};
    try {
      config = JSON.parse(configJson) as Record<string, unknown>;
      if (!config || typeof config !== "object" || Array.isArray(config)) {
        throw new Error("bad");
      }
    } catch {
      setError(t.configJson);
      return;
    }
    const reason = window.prompt(t.upsertReason);
    if (!reason || reason.trim().length < 3) return;
    setBusyId("create");
    const res = await apiRequest("/admin/integrations", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        key: key.trim(),
        displayName: displayName.trim(),
        enabled: true,
        config,
        reason: reason.trim(),
      }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setKey("");
    setDisplayName("");
    setConfigJson("{}");
    await load();
  }

  async function toggle(item: Integration) {
    const next = !item.enabled;
    const reason = window.prompt(
      t.toggleReason(next, item.key),
    );
    if (!reason || reason.trim().length < 3) return;
    setBusyId(item.id);
    const res = await apiRequest(`/admin/integrations/${item.id}`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ enabled: next, reason: reason.trim() }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load();
  }

  async function remove(item: Integration) {
    const reason = window.prompt(t.deleteNamedReason(item.key));
    if (!reason || reason.trim().length < 3) return;
    if (!window.confirm(t.deleteIntegrationConfirm(item.key))) return;
    setBusyId(item.id);
    const res = await apiRequest(`/admin/integrations/${item.id}`, {
      method: "DELETE",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ reason: reason.trim() }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load();
  }

  const field =
    "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100";

  return (
    <div className="space-y-6">
      <form
        onSubmit={upsert}
        className="max-w-xl space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4"
      >
        <p className="text-xs text-amber-300/90">
          {t.secretsHint}
        </p>
        <label className="block text-sm text-zinc-300">
          {t.keyLabel}
          <input
            className={field}
            value={key}
            onChange={(e) => setKey(e.target.value)}
            required
            minLength={1}
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.displayName}
          <input
            className={field}
            value={displayName}
            onChange={(e) => setDisplayName(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.configLabel}
          <textarea
            className={`${field} font-mono`}
            rows={3}
            value={configJson}
            onChange={(e) => setConfigJson(e.target.value)}
          />
        </label>
        <button
          type="submit"
          disabled={busyId === "create"}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {t.saveIntegration}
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
          {items.map((item) => (
            <li
              key={item.id}
              className="flex flex-wrap items-start justify-between gap-2 rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <div>
                <p className="font-medium">
                  {item.displayName ?? item.key}{" "}
                  <span className="font-mono text-xs text-zinc-500">
                    {item.key}
                  </span>
                </p>
                <p className="mt-1 text-xs text-zinc-500">
                  {item.enabled ? t.statusEnabled : t.statusDisabled}
                  {item.lastCheckStatus
                    ? ` · ${t.lastCheck(item.lastCheckStatus)}`
                    : ""}
                </p>
              </div>
              <div className="flex gap-1">
                <button
                  type="button"
                  disabled={busyId === item.id}
                  onClick={() => void toggle(item)}
                  className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                >
                  {item.enabled ? t.turnOff : t.turnOn}
                </button>
                <button
                  type="button"
                  disabled={busyId === item.id}
                  onClick={() => void remove(item)}
                  className="rounded bg-red-900/60 px-2 py-1 text-xs text-red-100 hover:bg-red-800 disabled:opacity-50"
                >
                  {t.delete}
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
