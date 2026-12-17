"use client";

import { useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import {
  analyticsPanelCopy,
  authActionLabel,
  authReasonLabel,
} from "@/lib/analytics-panel-copy";

type PeriodCounts = {
  last24h: number;
  last7d: number;
  last30d: number;
};

type AuthFailures = {
  generatedAt?: string;
  totals?: PeriodCounts;
  byReason?: Array<PeriodCounts & { reason: string }>;
  byAction?: Array<PeriodCounts & { action: string }>;
  byActionAndReason?: Array<
    PeriodCounts & { action: string; reason: string }
  >;
};

function StatCard({
  label,
  value,
}: {
  label: string;
  value: number | undefined;
}) {
  return (
    <div className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
      <div className="text-xs font-medium uppercase tracking-wide text-zinc-500">
        {label}
      </div>
      <div className="mt-1 text-2xl font-semibold tabular-nums text-white">
        {value ?? 0}
      </div>
    </div>
  );
}

function BreakdownTable({
  title,
  columns,
  rows,
  empty,
}: {
  title: string;
  columns: string[];
  rows: Array<{ key: string; cells: string[] }>;
  empty: string;
}) {
  return (
    <div className="overflow-hidden rounded-xl border border-zinc-800">
      <div className="border-b border-zinc-800 bg-zinc-900/60 px-4 py-3 text-sm font-medium text-white">
        {title}
      </div>
      {rows.length === 0 ? (
        <p className="px-4 py-6 text-sm text-zinc-500">{empty}</p>
      ) : (
        <div className="overflow-x-auto">
          <table className="w-full min-w-[36rem] text-left text-sm">
            <thead className="bg-zinc-900/40 text-xs uppercase tracking-wide text-zinc-500">
              <tr>
                {columns.map((col) => (
                  <th key={col} className="px-4 py-2 font-medium">
                    {col}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {rows.map((row) => (
                <tr
                  key={row.key}
                  className="border-t border-zinc-800/80 text-zinc-200"
                >
                  {row.cells.map((cell, i) => (
                    <td
                      key={`${row.key}-${i}`}
                      className={
                        i === 0
                          ? "px-4 py-2"
                          : "px-4 py-2 tabular-nums text-zinc-300"
                      }
                    >
                      {cell}
                    </td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

export function AuthFailuresPanel() {
  const { lang } = usePublicLocale();
  const t = analyticsPanelCopy(lang);
  const [data, setData] = useState<AuthFailures | null>(null);
  const [serverError, setServerError] = useState<string | null>(null);
  const [failed, setFailed] = useState(false);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const res = await apiGet<AuthFailures>("/admin/analytics/auth-failures");
      if (cancelled) return;
      if (!res.ok) {
        setFailed(true);
        setServerError(res.errorMessage ?? null);
      } else {
        setData(res.data);
      }
      setLoading(false);
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) {
    return <div className="text-sm text-zinc-400">{t.authLoading}</div>;
  }
  if (failed) {
    return (
      <div className="rounded-lg border border-red-900/50 bg-red-950/30 p-4 text-red-200">
        {serverError ?? t.error}
      </div>
    );
  }

  const totals = data?.totals;
  const maxReason = Math.max(
    1,
    ...(data?.byReason ?? []).map((r) => r.last30d),
  );
  const periodColumns = [t.h24, t.d7, t.d30];

  return (
    <section className="space-y-4">
      <div>
        <h2 className="text-xl font-semibold text-white">{t.authTitle}</h2>
        <p className="mt-1 max-w-3xl text-sm text-zinc-400">{t.authIntro}</p>
        {data?.generatedAt ? (
          <p className="mt-1 text-xs text-zinc-500">
            {t.asOf(new Date(data.generatedAt).toLocaleString(lang))}
          </p>
        ) : null}
      </div>

      <div className="grid gap-3 sm:grid-cols-3">
        <StatCard label={t.last24h} value={totals?.last24h} />
        <StatCard label={t.last7d} value={totals?.last7d} />
        <StatCard label={t.last30d} value={totals?.last30d} />
      </div>

      <div className="space-y-2">
        {(data?.byReason ?? []).slice(0, 8).map((row) => (
          <div key={row.reason}>
            <div className="mb-1 flex items-baseline justify-between gap-3 text-sm">
              <span className="text-zinc-200">
                {authReasonLabel(t, row.reason)}
              </span>
              <span className="tabular-nums text-zinc-400">
                {t.count30(row.last30d)}
              </span>
            </div>
            <div className="h-1.5 overflow-hidden rounded-full bg-zinc-800">
              <div
                className="h-full rounded-full bg-amber-500/80"
                style={{ width: `${(row.last30d / maxReason) * 100}%` }}
              />
            </div>
          </div>
        ))}
      </div>

      <BreakdownTable
        title={t.byReason}
        columns={[t.colReason, ...periodColumns]}
        empty={t.empty}
        rows={(data?.byReason ?? []).map((row) => ({
          key: row.reason,
          cells: [
            authReasonLabel(t, row.reason),
            String(row.last24h),
            String(row.last7d),
            String(row.last30d),
          ],
        }))}
      />

      <BreakdownTable
        title={t.byAction}
        columns={[t.colAction, ...periodColumns]}
        empty={t.empty}
        rows={(data?.byAction ?? []).map((row) => ({
          key: row.action,
          cells: [
            authActionLabel(t, row.action),
            String(row.last24h),
            String(row.last7d),
            String(row.last30d),
          ],
        }))}
      />

      <BreakdownTable
        title={t.byBoth}
        columns={[t.colAction, t.colReason, ...periodColumns]}
        empty={t.empty}
        rows={(data?.byActionAndReason ?? []).map((row) => ({
          key: `${row.action}:${row.reason}`,
          cells: [
            authActionLabel(t, row.action),
            authReasonLabel(t, row.reason),
            String(row.last24h),
            String(row.last7d),
            String(row.last30d),
          ],
        }))}
      />
    </section>
  );
}
