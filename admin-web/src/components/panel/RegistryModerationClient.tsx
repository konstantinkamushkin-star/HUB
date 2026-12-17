"use client";

import { useCallback, useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet, apiRequest } from "@/lib/api";
import { panelCopy } from "@/lib/panel-copy";
import { panelRestCopy } from "@/lib/panel-rest-copy";

type Row = {
  id: string;
  userId?: string;
  authorName?: string | null;
  postId?: string;
  text?: string | null;
  body?: string | null;
  caption?: string | null;
  content?: string | null;
  title?: string | null;
  locationName?: string | null;
  notes?: string | null;
  moderationStatus?: string | null;
};

export function RegistryModerationClient({
  listPath,
  moderationKind,
  titleField,
}: {
  listPath: string;
  moderationKind: "comments" | "dive-logs";
  titleField: "text" | "body" | "caption" | "notes" | "content";
}) {
  const [items, setItems] = useState<Row[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const { lang } = usePublicLocale();
  const t = panelCopy(lang);
  const rest = panelRestCopy(lang);

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<{ items?: Row[] } | Row[]>(listPath);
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
  }, [listPath]);

  useEffect(() => {
    void load();
  }, [load]);

  async function act(id: string, action: "hide" | "restore") {
    const reason = window.prompt(
      action === "hide" ? t.hideReason : t.restoreReason,
    );
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(
      `/admin/moderation/${moderationKind}/${id}/${action}`,
      {
        method: "PATCH",
        headers: {
          "Content-Type": "application/json",
          "x-admin-confirm-dangerous-action": "true",
        },
        body: JSON.stringify({ reason: reason.trim() }),
      },
    );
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
        {t.refresh}
      </button>
      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}
      {loading ? (
        <p className="text-sm text-zinc-500">{t.loading}</p>
      ) : items.length === 0 ? (
        <p className="text-sm text-zinc-500">{t.empty}</p>
      ) : (
        <ul className="space-y-3">
          {items.map((row) => {
            const preview =
              [row.title, row.locationName, row[titleField], row.content, row.text, row.body, row.caption, row.notes]
                .map((value) => String(value ?? "").trim())
                .find((value) => value.length > 0) ?? "";
            return (
              <li
                key={row.id}
                className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3 text-sm text-zinc-200"
              >
                <div className="flex flex-wrap items-start justify-between gap-2">
                  <div>
                    <p className="font-medium line-clamp-3">{preview || "—"}</p>
                    <p className="mt-1 text-xs text-zinc-400">
                      {row.moderationStatus
                        ? (rest.statusWord[row.moderationStatus] ?? row.moderationStatus)
                        : "—"}
                      {row.authorName ? ` · ${row.authorName}` : ""}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    <button
                      type="button"
                      disabled={busyId === row.id}
                      onClick={() => void act(row.id, "hide")}
                      className="rounded bg-rose-800 px-2 py-1 text-xs hover:bg-rose-700 disabled:opacity-50"
                    >
                      {t.hide}
                    </button>
                    <button
                      type="button"
                      disabled={busyId === row.id}
                      onClick={() => void act(row.id, "restore")}
                      className="rounded bg-emerald-800 px-2 py-1 text-xs hover:bg-emerald-700 disabled:opacity-50"
                    >
                      {t.restore}
                    </button>
                  </div>
                </div>
              </li>
            );
          })}
        </ul>
      )}
    </div>
  );
}
