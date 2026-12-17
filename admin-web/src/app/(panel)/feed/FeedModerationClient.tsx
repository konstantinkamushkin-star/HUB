"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type FeedPost = {
  id: string;
  userId?: string;
  authorName?: string | null;
  content?: string | null;
  caption?: string | null;
  moderationStatus?: string | null;
  createdAt?: string;
};

export function FeedModerationClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<FeedPost[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<{ items?: FeedPost[] } | FeedPost[]>(
      "/admin/registry/feed-posts?limit=50",
    );
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
    } else {
      const data = res.data;
      setItems(
        Array.isArray(data)
          ? data
          : Array.isArray(data?.items)
            ? data.items
            : [],
      );
      setError(null);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(id: string, action: "hide" | "restore") {
    const reason = window.prompt(
      action === "hide" ? t.hideReason : t.restoreReason,
    );
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/moderation/posts/${id}/${action}`, {
      method: "PATCH",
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

  return (
    <div className="space-y-4">
      <button
        type="button"
        onClick={() => void load()}
        className="rounded border border-zinc-700 px-3 py-1 text-sm text-zinc-200"
      >
        <PanelText name="refresh" />
      </button>
      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}
      {loading ? (
        <PanelBusy />
      ) : items.length === 0 ? (
        <p className="text-sm text-zinc-500">{t.noPosts}</p>
      ) : (
        <ul className="space-y-3">
          {items.map((p) => (
            <li
              key={p.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <p className="font-medium line-clamp-3">
                    {(p.content || p.caption || "").trim() || "—"}
                  </p>
                  <p className="mt-1 text-xs text-zinc-400">
                    {p.moderationStatus
                      ? (t.statusWord[p.moderationStatus] ?? p.moderationStatus)
                      : "—"}
                    {p.authorName ? ` · ${p.authorName}` : ""}
                  </p>
                </div>
                <div className="flex gap-2">
                  <button
                    type="button"
                    disabled={busyId === p.id}
                    onClick={() => void act(p.id, "hide")}
                    className="rounded bg-rose-800 px-2 py-1 text-xs hover:bg-rose-700 disabled:opacity-50"
                  >
                    {t.hide}
                  </button>
                  <button
                    type="button"
                    disabled={busyId === p.id}
                    onClick={() => void act(p.id, "restore")}
                    className="rounded bg-emerald-800 px-2 py-1 text-xs hover:bg-emerald-700 disabled:opacity-50"
                  >
                    {t.restore}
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
