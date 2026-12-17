"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { apiGet, apiRequest } from "@/lib/api";
import { adminOpsCopy, reportPriorityLabel, reportStatusLabel } from "@/lib/admin-ops-copy";
import { panelRestCopy } from "@/lib/panel-rest-copy";

type ReportRow = {
  id: string;
  targetType: string;
  targetId: string;
  targetName?: string | null;
  reporterName?: string | null;
  reasonCode?: string | null;
  message?: string | null;
  status: string;
  priority: string;
  createdAt?: string;
};

const STATUSES = ["new", "in_review", "resolved", "rejected", "escalated"] as const;

export function ReportsClient() {
  const { lang } = usePublicLocale();
  const t = adminOpsCopy(lang);
  const targets = panelRestCopy(lang).targetWord;
  const [rows, setRows] = useState<ReportRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [filter, setFilter] = useState("new");
  const [busyId, setBusyId] = useState<string | null>(null);

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    const q = filter ? `?status=${encodeURIComponent(filter)}&limit=100` : "?limit=100";
    const res = await apiGet<ReportRow[]>(`/admin/reports${q}`);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setRows([]);
    } else {
      setRows(Array.isArray(res.data) ? res.data : []);
    }
    setLoading(false);
  }, [filter]);

  useEffect(() => {
    void load();
  }, [load]);

  async function setStatus(id: string, status: string) {
    const reason = window.prompt(t.resolution, reportStatusLabel(t, status));
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/reports/${id}/status`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ status, resolution: reason.trim(), reason: reason.trim() }),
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
      <div className="flex flex-wrap items-center gap-3">
        <label className="text-sm text-zinc-400">
          {t.status}{" "}
          <select
            className="ml-2 rounded border border-zinc-700 bg-zinc-950 px-2 py-1 text-zinc-100"
            value={filter}
            onChange={(e) => setFilter(e.target.value)}
          >
            <option value="">{t.allStatuses}</option>
            {STATUSES.map((s) => (
              <option key={s} value={s}>
                {reportStatusLabel(t, s)}
              </option>
            ))}
          </select>
        </label>
        <button
          type="button"
          onClick={() => void load()}
          className="rounded border border-zinc-700 px-3 py-1 text-sm text-zinc-200 hover:border-zinc-500"
        >
          <PanelText name="refresh" />
        </button>
      </div>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <PanelBusy />
      ) : rows.length === 0 ? (
        <p className="text-sm text-zinc-500">{t.noReports}</p>
      ) : (
        <ul className="space-y-3">
          {rows.map((r) => (
            <li
              key={r.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <p className="font-medium">
                    {targets[r.targetType] ?? r.targetType}
                    {r.targetName ? ` · ${r.targetName}` : ""}
                  </p>
                  <p className="mt-1 text-zinc-400">
                    {reportStatusLabel(t, r.status)} / {reportPriorityLabel(t, r.priority)}
                    {r.reporterName ? ` · ${r.reporterName}` : ""}
                  </p>
                  {r.message ? (
                    <p className="mt-2 whitespace-pre-wrap text-zinc-300">{r.message}</p>
                  ) : null}
                </div>
                <div className="flex flex-wrap gap-2">
                  {STATUSES.filter((s) => s !== r.status).map((s) => (
                    <button
                      key={s}
                      type="button"
                      disabled={busyId === r.id}
                      onClick={() => void setStatus(r.id, s)}
                      className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                    >
                      → {reportStatusLabel(t, s)}
                    </button>
                  ))}
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
