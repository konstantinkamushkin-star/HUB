"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet } from "@/lib/api";

type Job = {
  id: string;
  type?: string | null;
  status?: string | null;
  format?: string | null;
  createdAt?: string;
  errorMessage?: string | null;
};

function formatStamp(raw: string | undefined, lang: string): string {
  if (!raw) return "—";
  const d = new Date(raw);
  return Number.isNaN(d.getTime()) ? "—" : d.toLocaleString(lang);
}

export function DataJobsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Job[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Job[] | { items?: Job[] }>("/admin/data-jobs");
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

  return (
    <div className="space-y-4">
      <p className="rounded border border-amber-900/40 bg-amber-950/20 px-3 py-2 text-sm text-amber-100/90">
        {t.jobsDisabled}
      </p>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <PanelBusy />
      ) : (
        <ul className="space-y-2">
          {items.map((j) => (
            <li
              key={j.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <p className="font-medium">
                {t.statusWord[j.type ?? ""] ?? j.type ?? t.jobFallback} ·{" "}
                {t.statusWord[j.status ?? ""] ?? j.status ?? "?"}
              </p>
              <p className="mt-1 text-xs text-zinc-500">
                {formatStamp(j.createdAt, lang)}
                {j.format ? ` · ${j.format}` : ""}
                {j.errorMessage ? ` · ${j.errorMessage}` : ""}
              </p>
            </li>
          ))}
          {items.length === 0 ? (
            <li className="text-sm text-zinc-500">{t.noJobs}</li>
          ) : null}
        </ul>
      )}
    </div>
  );
}
