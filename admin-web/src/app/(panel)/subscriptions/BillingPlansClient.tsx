"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type Plan = {
  id: string;
  code?: string;
  name?: string | null;
  priceCents?: number;
  currency?: string | null;
  billingInterval?: string | null;
  active?: boolean;
};

function planLabel(plan: Plan): string {
  return plan.name?.trim() || plan.code?.trim() || "—";
}

export function BillingPlansClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<Plan[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [code, setCode] = useState("");
  const [name, setName] = useState("");
  const [priceCents, setPriceCents] = useState("0");
  const [interval, setInterval] = useState("monthly");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Plan[] | { items?: Plan[] }>(
      "/admin/billing/plans?limit=50",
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
    const reason = window.prompt(t.planCreateReason);
    if (!reason || reason.trim().length < 3) return;
    setBusyId("create");
    const res = await apiRequest("/admin/billing/plans", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        code: code.trim(),
        name: name.trim(),
        priceCents: Number(priceCents) || 0,
        billingInterval: interval,
        active: true,
        reason: reason.trim(),
      }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setCode("");
    setName("");
    setPriceCents("0");
    await load();
  }

  async function toggleActive(plan: Plan) {
    const next = !plan.active;
    const reason = window.prompt(
      t.planToggle(next, planLabel(plan)),
    );
    if (!reason || reason.trim().length < 3) return;
    setBusyId(plan.id);
    const res = await apiRequest(`/admin/billing/plans/${plan.id}`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ active: next, reason: reason.trim() }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load();
  }

  async function remove(plan: Plan) {
    const reason = window.prompt(t.deleteNamedReason(planLabel(plan)));
    if (!reason || reason.trim().length < 3) return;
    if (!window.confirm(t.planDeleteConfirm)) return;
    setBusyId(plan.id);
    const res = await apiRequest(`/admin/billing/plans/${plan.id}`, {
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
          {t.codeLabel}
          <input
            className={field}
            value={code}
            onChange={(e) => setCode(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.nameLabel}
          <input
            className={field}
            value={name}
            onChange={(e) => setName(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.priceCentsLabel}
          <input
            className={field}
            type="number"
            min={0}
            value={priceCents}
            onChange={(e) => setPriceCents(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.intervalLabel}
          <select
            className={field}
            value={interval}
            onChange={(e) => setInterval(e.target.value)}
          >
            <option value="monthly">{t.intervalMonthly}</option>
            <option value="yearly">{t.intervalYearly}</option>
            <option value="lifetime">{t.intervalLifetime}</option>
          </select>
        </label>
        <button
          type="submit"
          disabled={busyId === "create"}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {t.createPlan}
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
          {items.map((p) => (
            <li
              key={p.id}
              className="flex flex-wrap items-start justify-between gap-2 rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <div>
                <p className="font-medium">{p.name?.trim() || p.code?.trim() || "—"}</p>
                <p className="mt-1 text-xs text-zinc-500">
                  {[
                    p.code?.trim(),
                    `${p.priceCents ?? 0}${p.currency?.trim() ? ` ${p.currency.trim()}` : ""}`,
                    p.billingInterval === "monthly"
                      ? t.intervalMonthly
                      : p.billingInterval === "yearly"
                        ? t.intervalYearly
                        : p.billingInterval === "lifetime"
                          ? t.intervalLifetime
                          : "—",
                    p.active ? t.statusEnabled : t.statusDisabled,
                  ]
                    .filter((part) => part && part.trim())
                    .join(" · ")}
                </p>
              </div>
              <div className="flex gap-1">
                <button
                  type="button"
                  disabled={busyId === p.id}
                  onClick={() => void toggleActive(p)}
                  className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                >
                  {p.active ? t.deactivate : t.activate}
                </button>
                <button
                  type="button"
                  disabled={busyId === p.id}
                  onClick={() => void remove(p)}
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
