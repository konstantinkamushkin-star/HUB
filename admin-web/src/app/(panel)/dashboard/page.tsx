"use client";

import { useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import { dashboardCopy } from "@/lib/dashboard-copy";

type Overview = {
  generatedAt?: string;
  counts?: Record<string, number>;
  systemHealth?: Record<string, unknown>;
};

function HealthValue({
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
            const row = item as {
              kind?: string;
              message?: string;
              statusCode?: number;
            };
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
              <HealthValue value={nested} labels={labels} />
            </dd>
          </div>
        ))}
      </dl>
    );
  }
  return <span>{String(value)}</span>;
}

export default function DashboardPage() {
  const { lang } = usePublicLocale();
  const copy = dashboardCopy(lang);
  const [data, setData] = useState<Overview | null>(null);
  const [err, setErr] = useState<string | null>(null);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let c = false;
    (async () => {
      const res = await apiGet<Overview>("/admin/dashboard/overview");
      if (c) return;
      if (!res.ok) setErr(res.errorMessage ?? copy.error);
      else setData(res.data);
      setLoading(false);
    })();
    return () => {
      c = true;
    };
  }, []);

  if (loading) {
    return (
      <div
        className="min-h-[40vh] text-zinc-400"
        style={{ color: "#a1a1aa", fontFamily: "system-ui, sans-serif" }}
      >
        {copy.loading}
      </div>
    );
  }
  if (err) {
    return (
      <div className="rounded-lg border border-red-900/50 bg-red-950/30 p-4 text-red-200">
        {err}
      </div>
    );
  }

  const counts = data?.counts ?? {};

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-semibold text-white">{copy.title}</h1>
        {data?.generatedAt ? (
          <p className="mt-1 text-sm text-zinc-500">
            {copy.asOf(new Date(data.generatedAt).toLocaleString(lang))}
          </p>
        ) : null}
      </div>

      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        {Object.entries(counts).map(([key, value]) => (
          <div
            key={key}
            className="rounded-xl border border-zinc-800 bg-zinc-900/40 p-4"
          >
            <div className="text-xs font-medium uppercase tracking-wide text-zinc-500">
              {copy.labels[key] ?? key}
            </div>
            <div className="mt-1 text-2xl font-semibold tabular-nums text-white">
              {value}
            </div>
          </div>
        ))}
      </div>

      {data?.systemHealth ? (
        <div className="space-y-2">
          <h2 className="text-lg font-medium text-white">
            {copy.health}
          </h2>
          <dl className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
            {Object.entries(data.systemHealth).map(([key, value]) => (
              <div
                key={key}
                className="rounded-xl border border-zinc-800 bg-zinc-900/40 px-3 py-2"
              >
                <dt className="text-xs text-zinc-500">{copy.healthLabels[key] ?? key}</dt>
                <dd className="mt-1 font-mono text-sm text-zinc-100">
                  <HealthValue value={value} labels={copy.healthLabels} />
                </dd>
              </div>
            ))}
          </dl>
        </div>
      ) : null}
    </div>
  );
}
