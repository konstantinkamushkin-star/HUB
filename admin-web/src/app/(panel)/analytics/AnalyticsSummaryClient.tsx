"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useEffect, useState } from "react";
import { apiGet } from "@/lib/api";
import { analyticsPanelCopy } from "@/lib/analytics-panel-copy";
import { dashboardCopy } from "@/lib/dashboard-copy";

function NumberGrid({
  data,
  labelFor,
}: {
  data: Record<string, number>;
  labelFor: (key: string) => string;
}) {
  const entries = Object.entries(data);
  if (entries.length === 0) return null;
  return (
    <dl className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
      {entries.map(([key, value]) => (
        <div
          key={key}
          className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2"
        >
          <dt className="text-xs text-zinc-500">{labelFor(key)}</dt>
          <dd className="mt-1 text-lg font-semibold text-zinc-100">{value}</dd>
        </div>
      ))}
    </dl>
  );
}

function HealthTree({
  value,
  labels,
}: {
  value: unknown;
  labels: Record<string, string>;
}) {
  if (Array.isArray(value)) {
    if (value.length === 0) return <span className="text-zinc-500">0</span>;
    return (
      <ul className="mt-1 space-y-1">
        {value.slice(0, 5).map((item, index) => {
          if (item && typeof item === "object") {
            const row = item as { kind?: string; message?: string; statusCode?: number };
            const kind = row.kind ? (labels[row.kind] ?? row.kind) : "";
            return (
              <li key={index} className="text-xs text-zinc-300">
                {kind}
                {row.statusCode ? ` ${row.statusCode}` : ""}
                {row.message ? ` · ${row.message}` : ""}
              </li>
            );
          }
          return <li key={index}>{String(item)}</li>;
        })}
      </ul>
    );
  }
  if (value && typeof value === "object") {
    return (
      <dl className="mt-1 space-y-1">
        {Object.entries(value as Record<string, unknown>).map(([key, nested]) => (
          <div key={key}>
            <dt className="text-[11px] text-zinc-500">{labels[key] ?? key}</dt>
            <dd>
              <HealthTree value={nested} labels={labels} />
            </dd>
          </div>
        ))}
      </dl>
    );
  }
  return <span>{String(value)}</span>;
}

function formatStamp(value: string, lang: string): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString(lang);
}

export function AnalyticsSummaryClient() {
  const { lang } = usePublicLocale();
  const t = analyticsPanelCopy(lang);
  const dash = dashboardCopy(lang);
  const [summary, setSummary] = useState<Record<string, unknown> | null>(null);
  const [errors, setErrors] = useState<Record<string, unknown> | null>(null);
  const [events, setEvents] = useState<unknown[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const [s, e, ev] = await Promise.all([
        apiGet<Record<string, unknown>>("/admin/analytics/summary"),
        apiGet<Record<string, unknown>>("/admin/error-stats"),
        apiGet<unknown[] | { items?: unknown[] }>(
          "/admin/analytics/events?limit=30",
        ),
      ]);
      if (cancelled) return;
      if (!s.ok) {
        setError(s.errorMessage || `${t.error} HTTP ${s.status}`);
      } else {
        setSummary(s.data ?? null);
      }
      if (e.ok) setErrors(e.data ?? null);
      if (ev.ok) {
        const data = ev.data;
        setEvents(
          Array.isArray(data)
            ? data
            : Array.isArray((data as { items?: unknown[] })?.items)
              ? ((data as { items: unknown[] }).items)
              : [],
        );
      }
      setLoading(false);
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <PanelBusy />;

  return (
    <div className="space-y-8">
      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      <section className="space-y-2">
        <h2 className="text-sm font-semibold text-zinc-200">{t.countsTitle}</h2>
        {summary &&
        typeof summary.overview === "object" &&
        summary.overview &&
        "counts" in summary.overview &&
        summary.overview.counts &&
        typeof summary.overview.counts === "object" ? (
          <NumberGrid
            data={summary.overview.counts as Record<string, number>}
            labelFor={(key) => dash.labels[key] ?? key}
          />
        ) : (
          <p className="text-sm text-zinc-500">{t.noData}</p>
        )}
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-semibold text-zinc-200">{t.modulesTitle}</h2>
        {summary &&
        typeof summary.tzModules === "object" &&
        summary.tzModules ? (
          <NumberGrid
            data={summary.tzModules as Record<string, number>}
            labelFor={(key) =>
              dash.labels[key === "marineSpeciesTotal" ? "marineSpecies" : key] ?? key
            }
          />
        ) : null}
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-semibold text-zinc-200">{t.tiersTitle}</h2>
        {Array.isArray(summary?.usersBySubscriptionTier) &&
        summary.usersBySubscriptionTier.length > 0 ? (
          <NumberGrid
            data={Object.fromEntries(
              (
                summary.usersBySubscriptionTier as Array<{ tier?: string; count?: number }>
              ).map((row) => [
                row.tier || "(none)",
                row.count ?? 0,
              ]),
            )}
            labelFor={(key) =>
              key === "(none)"
                ? t.tierNone
                : key === "active"
                  ? t.tierActive
                  : key === "expired"
                    ? t.tierExpired
                    : key
            }
          />
        ) : (
          <p className="text-sm text-zinc-500">{t.noData}</p>
        )}
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-semibold text-zinc-200">{t.backendErrors}</h2>
        {errors ? (
          <div className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-100">
            <HealthTree value={errors} labels={dash.healthLabels} />
          </div>
        ) : (
          <p className="text-sm text-zinc-500">{t.noData}</p>
        )}
      </section>

      <section className="space-y-2">
        <h2 className="text-sm font-semibold text-zinc-200">
          {t.recentEvents}
        </h2>
        <ul className="space-y-1">
          {events.map((ev, i) => {
            const row = ev as {
              id?: string;
              name?: string;
              createdAt?: string;
            };
            return (
              <li
                key={row.id ?? i}
                className="rounded border border-zinc-800 bg-zinc-900/30 px-3 py-1.5 text-xs text-zinc-300"
              >
                {row.name ? (t.events[row.name] ?? row.name) : t.eventFallback}
                {row.createdAt ? (
                  <span className="text-zinc-500">
                    {" "}
                    · {formatStamp(row.createdAt, lang)}
                  </span>
                ) : null}
              </li>
            );
          })}
          {events.length === 0 ? (
            <li className="text-sm text-zinc-500">{t.noEvents}</li>
          ) : null}
        </ul>
      </section>
    </div>
  );
}
