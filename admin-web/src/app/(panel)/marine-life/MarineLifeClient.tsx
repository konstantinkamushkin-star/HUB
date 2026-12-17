"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type Species = {
  id: string;
  scientificName?: string | null;
  commonName?: string | null;
  family?: string | null;
  status?: string | null;
};

const STATUSES = ["draft", "published", "hidden"] as const;

export function MarineLifeClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Species[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [commonName, setCommonName] = useState("");
  const [scientificName, setScientificName] = useState("");
  const [family, setFamily] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Species[] | { items?: Species[] }>(
      "/admin/marine-species?limit=100",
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

  async function create(e: React.FormEvent) {
    e.preventDefault();
    setBusyId("create");
    const res = await apiRequest("/admin/marine-species", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        commonName: commonName.trim(),
        scientificName: scientificName.trim(),
        family: family.trim() || undefined,
        status: "draft",
      }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setCommonName("");
    setScientificName("");
    setFamily("");
    await load();
  }

  async function setStatus(id: string, status: string) {
    setBusyId(id);
    const res = await apiRequest(`/admin/marine-species/${id}`, {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ status }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load();
  }

  async function remove(id: string) {
    const reason = window.prompt(t.deleteSpeciesReason);
    if (!reason || reason.trim().length < 3) return;
    if (!window.confirm(t.deleteSpeciesConfirm)) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/marine-species/${id}`, {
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
        onSubmit={create}
        className="max-w-xl space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4"
      >
        <label className="block text-sm text-zinc-300">
          {t.commonName}
          <input
            className={field}
            value={commonName}
            onChange={(e) => setCommonName(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.scientificName}
          <input
            className={field}
            value={scientificName}
            onChange={(e) => setScientificName(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.familyLabel}
          <input
            className={field}
            value={family}
            onChange={(e) => setFamily(e.target.value)}
          />
        </label>
        <button
          type="submit"
          disabled={busyId === "create"}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {t.createDraft}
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
              key={s.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <p className="font-medium">
                    {s.commonName?.trim() || s.scientificName?.trim() || "—"}
                  </p>
                  <p className="mt-1 text-xs italic text-zinc-500">
                    {[
                      s.commonName?.trim() ? s.scientificName : null,
                      s.family,
                      s.status ? (t.statusWord[s.status] ?? s.status) : null,
                    ]
                      .filter(Boolean)
                      .join(" · ") || "—"}
                  </p>
                </div>
                <div className="flex flex-wrap gap-1">
                  {STATUSES.filter((st) => st !== s.status).map((st) => (
                    <button
                      key={st}
                      type="button"
                      disabled={busyId === s.id}
                      onClick={() => void setStatus(s.id, st)}
                      className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                    >
                      → {t.statusWord[st] ?? st}
                    </button>
                  ))}
                  <button
                    type="button"
                    disabled={busyId === s.id}
                    onClick={() => void remove(s.id)}
                    className="rounded bg-red-900/60 px-2 py-1 text-xs text-red-100 hover:bg-red-800 disabled:opacity-50"
                  >
                    {t.delete}
                  </button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
