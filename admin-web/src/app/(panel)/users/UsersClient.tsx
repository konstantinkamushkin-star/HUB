"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { apiGet, apiRequest } from "@/lib/api";
import { accountStatusLabel, adminPeopleCopy, roleLabel } from "@/lib/admin-people-copy";

type UserRow = {
  id: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
  role?: string | null;
  accountStatus?: string | null;
};

type ListResponse = {
  items: UserRow[];
  total: number;
};

const STATUSES = ["active", "pending", "suspended", "banned"] as const;
const ROLES = [
  "SUPER_ADMIN",
  "ADMIN",
  "MODERATOR",
  "SUPPORT",
  "CONTENT_MANAGER",
  "FINANCE_MANAGER",
] as const;

export function UsersClient() {
  const { lang } = usePublicLocale();
  const t = adminPeopleCopy(lang);
  const [query, setQuery] = useState("");
  const [items, setItems] = useState<UserRow[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);

  const load = useCallback(async (q: string) => {
    setLoading(true);
    setError(null);
    const path = q.trim()
      ? `/admin/users?query=${encodeURIComponent(q.trim())}&limit=50`
      : `/admin/users?limit=50`;
    const res = await apiGet<ListResponse>(path);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
      setTotal(0);
    } else {
      setItems(res.data?.items ?? []);
      setTotal(res.data?.total ?? 0);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load("");
  }, [load]);

  async function patchStatus(id: string, status: string) {
    const reason = window.prompt(t.statusReason(accountStatusLabel(t, status)));
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/users/${id}/status`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ status, reason: reason.trim() }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load(query);
  }

  async function patchRole(id: string, role: string) {
    const reason = window.prompt(t.roleReason(roleLabel(t, role)));
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/users/${id}/role`, {
      method: "PATCH",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({ role, reason: reason.trim() }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    await load(query);
  }

  return (
    <div className="space-y-4">
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void load(query);
        }}
      >
        <input
          className="min-w-[220px] flex-1 rounded border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100"
          placeholder={t.userSearchPlaceholder}
          value={query}
          onChange={(e) => setQuery(e.target.value)}
        />
        <button
          type="submit"
          className="rounded bg-sky-700 px-4 py-2 text-sm font-medium text-white hover:bg-sky-600"
        >
          <PanelText name="search" />
        </button>
      </form>

      <p className="text-xs text-zinc-500">
        {t.shown(items.length, total)}
      </p>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      {loading ? (
        <PanelBusy />
      ) : (
        <ul className="space-y-3">
          {items.map((u) => (
            <li
              key={u.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <p className="font-medium">
                    {[u.firstName, u.lastName].filter(Boolean).join(" ") || u.email || "—"}
                    {[u.firstName, u.lastName].some(Boolean) && u.email ? (
                      <span className="text-zinc-500"> {u.email}</span>
                    ) : null}
                  </p>
                  <p className="mt-1 text-xs text-zinc-400">
                    {u.accountStatus ? accountStatusLabel(t, u.accountStatus) : "?"} · {roleLabel(t, u.role ?? "USER")}
                  </p>
                </div>
                <div className="flex flex-col gap-2 sm:items-end">
                  <label className="text-xs text-zinc-400">
                    {t.status}{" "}
                    <select
                      className="ml-1 rounded border border-zinc-700 bg-zinc-950 px-2 py-1 text-zinc-100"
                      disabled={busyId === u.id}
                      value={u.accountStatus ?? "active"}
                      onChange={(e) => void patchStatus(u.id, e.target.value)}
                    >
                      {STATUSES.map((s) => (
                        <option key={s} value={s}>
                          {accountStatusLabel(t, s)}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="text-xs text-zinc-400">
                    {t.role}{" "}
                    <select
                      className="ml-1 rounded border border-zinc-700 bg-zinc-950 px-2 py-1 text-zinc-100"
                      disabled={busyId === u.id}
                      value={
                        u.role && ROLES.includes(u.role as (typeof ROLES)[number])
                          ? u.role
                          : ""
                      }
                      onChange={(e) => {
                        const next = e.target.value;
                        if (!next) return;
                        void patchRole(u.id, next);
                      }}
                    >
                      <option value="">
                        {u.role && !ROLES.includes(u.role as (typeof ROLES)[number])
                          ? roleLabel(t, u.role)
                          : t.assign}
                      </option>
                      {ROLES.map((r) => (
                        <option key={r} value={r}>
                          {roleLabel(t, r)}
                        </option>
                      ))}
                    </select>
                  </label>
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
