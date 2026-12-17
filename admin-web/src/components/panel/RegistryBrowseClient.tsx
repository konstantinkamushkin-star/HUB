"use client";

import { useCallback, useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import { panelCopy } from "@/lib/panel-copy";
import { panelRestCopy } from "@/lib/panel-rest-copy";

type Row = {
  id: string;
  name?: string | null;
  title?: string | null;
  city?: string | null;
  country?: string | null;
  status?: string | null;
  verificationStatus?: string | null;
  queryHint?: string | null;
};

export function RegistryBrowseClient({
  listPath,
  queryParam = "query",
}: {
  listPath: string;
  queryParam?: string;
}) {
  const [items, setItems] = useState<Row[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [q, setQ] = useState("");
  const { lang } = usePublicLocale();
  const t = panelCopy(lang);
  const rest = panelRestCopy(lang);
  const statusLabel = (code?: string | null) =>
    code ? (rest.statusWord[code] ?? code) : "";

  const load = useCallback(
    async (query: string) => {
      setLoading(true);
      const sep = listPath.includes("?") ? "&" : "?";
      const path = query.trim()
        ? `${listPath}${sep}${queryParam}=${encodeURIComponent(query.trim())}`
        : listPath;
      const res = await apiGet<{ items?: Row[] } | Row[]>(path);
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
    },
    [listPath, queryParam],
  );

  useEffect(() => {
    void load("");
  }, [load]);

  return (
    <div className="space-y-4">
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void load(q);
        }}
      >
        <input
          className="min-w-[180px] flex-1 rounded border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100"
          placeholder={t.search}
          value={q}
          onChange={(e) => setQ(e.target.value)}
        />
        <button
          type="submit"
          className="rounded bg-zinc-700 px-3 py-2 text-sm text-white hover:bg-zinc-600"
        >
          {t.search}
        </button>
      </form>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <p className="text-sm text-zinc-500">{t.loading}</p>
      ) : (
        <ul className="space-y-2">
          {items.map((row) => (
            <li
              key={row.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <p className="font-medium">{row.name?.trim() || row.title?.trim() || "—"}</p>
              <p className="mt-1 text-xs text-zinc-500">
                {[row.city, row.country].filter(Boolean).join(", ") || "—"}
                {row.status ? ` · ${statusLabel(row.status)}` : ""}
                {row.verificationStatus
                  ? ` · ${t.nav["/verification"]}: ${statusLabel(row.verificationStatus)}`
                  : ""}
              </p>
            </li>
          ))}
          {items.length === 0 ? (
            <li className="text-sm text-zinc-500">{t.nothingFound}</li>
          ) : null}
        </ul>
      )}
    </div>
  );
}
