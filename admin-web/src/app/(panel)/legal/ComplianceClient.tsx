"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type ComplianceRow = {
  id: string;
  type?: string;
  status?: string;
  userId?: string | null;
  subjectEmail?: string | null;
  createdAt?: string;
};

const STATUSES = ["pending", "in_review", "completed", "rejected"] as const;

type UserHit = {
  id: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
};

const USER_ID =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function personLabel(user: UserHit): string {
  const name = [user.firstName, user.lastName].filter(Boolean).join(" ").trim();
  return name || user.email?.trim() || "—";
}

export function ComplianceClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<ComplianceRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [userId, setUserId] = useState("");
  const [personLabelText, setPersonLabelText] = useState("");
  const [query, setQuery] = useState("");
  const [hits, setHits] = useState<UserHit[]>([]);
  const [searching, setSearching] = useState(false);
  const [reqType, setReqType] = useState("export_data");
  const [createReason, setCreateReason] = useState("");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<ComplianceRow[] | { items?: ComplianceRow[] }>(
      "/admin/compliance/requests?limit=100",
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

  async function createRequest(e: React.FormEvent) {
    e.preventDefault();
    const reason = createReason.trim();
    if (reason.length < 3) {
      setError(t.reasonRequired);
      return;
    }
    setBusyId("create");
    const res = await apiRequest("/admin/compliance/requests", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        type: reqType,
        userId: userId.trim(),
        reason,
      }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setUserId("");
    setPersonLabelText("");
    setQuery("");
    setHits([]);
    setCreateReason("");
    await load();
  }

  function choosePerson(user: UserHit) {
    setUserId(user.id);
    setPersonLabelText(personLabel(user));
    setQuery("");
    setHits([]);
    setError(null);
  }

  async function findPerson() {
    const raw = query.trim();
    if (!raw) return;
    if (USER_ID.test(raw)) {
      choosePerson({ id: raw });
      return;
    }
    setSearching(true);
    setError(null);
    const res = await apiGet<{ items?: UserHit[] }>(
      `/admin/users?query=${encodeURIComponent(raw)}&limit=20`,
    );
    setSearching(false);
    if (!res.ok) {
      setHits([]);
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    const found = res.data?.items ?? [];
    if (found.length === 1) {
      choosePerson(found[0]);
      return;
    }
    setHits(found);
    if (found.length === 0) setError(t.noPeople);
  }

  async function setStatus(id: string, status: string) {
    const reason = window.prompt(t.statusReason(status));
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/compliance/requests/${id}`, {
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
    await load();
  }

  const field =
    "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100";

  return (
    <div className="space-y-6">
      <form
        onSubmit={createRequest}
        className="max-w-xl space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4"
      >
        <p className="text-sm text-zinc-400">
          {t.complianceIntro}
        </p>
        <label className="block text-sm text-zinc-300">
          {t.typeLabel}
          <select
            className={field}
            value={reqType}
            onChange={(e) => setReqType(e.target.value)}
          >
            <option value="export_data">{t.exportData}</option>
            <option value="delete_data">{t.deleteData}</option>
          </select>
        </label>
        <div className="space-y-2 text-sm text-zinc-300">
          <span className="block">{t.personSearch}</span>
          <div className="flex gap-2">
            <input
              className={field + " mt-0"}
              value={query}
              placeholder={t.personSearch}
              onChange={(e) => setQuery(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  void findPerson();
                }
              }}
            />
            <button
              type="button"
              disabled={searching || !query.trim()}
              onClick={() => void findPerson()}
              className="shrink-0 rounded-md border border-zinc-600 px-3 py-2 text-sm text-zinc-100 hover:bg-zinc-800 disabled:opacity-50"
            >
              {searching ? "…" : t.filter}
            </button>
          </div>
          {hits.length > 1 ? (
            <div className="flex flex-wrap gap-2">
              {hits.map((person) => (
                <button
                  key={person.id}
                  type="button"
                  onClick={() => choosePerson(person)}
                  className="rounded-full border border-zinc-700 px-3 py-1 text-sm text-zinc-100 hover:bg-zinc-800"
                >
                  {personLabel(person)}
                </button>
              ))}
            </div>
          ) : null}
          {userId ? (
            <p className="text-sm text-zinc-100">
              {t.choosePerson}: {personLabelText || "—"}
            </p>
          ) : (
            <p className="text-xs text-zinc-500">{t.choosePerson}</p>
          )}
        </div>
        <label className="block text-sm text-zinc-300">
          {t.reasonLabel}
          <input
            className={field}
            value={createReason}
            onChange={(e) => setCreateReason(e.target.value)}
            required
            minLength={3}
          />
        </label>
        <button
          type="submit"
          disabled={busyId === "create" || !userId.trim()}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {t.create}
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
        <ul className="space-y-3">
          {items.map((r) => (
            <li
              key={r.id}
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <p className="font-medium">
                    {(r.type === "export_data"
                      ? t.exportData
                      : r.type === "delete_data"
                        ? t.deleteData
                        : r.type) ?? "?"} · {r.status ? (t.statusWord[r.status] ?? r.status) : "?"}
                  </p>
                  <p className="mt-1 text-xs text-zinc-400">
                    {r.subjectEmail?.trim() || "—"}
                  </p>
                </div>
                <div className="flex flex-wrap gap-1">
                  {STATUSES.filter((s) => s !== r.status).map((s) => (
                    <button
                      key={s}
                      type="button"
                      disabled={busyId === r.id}
                      onClick={() => void setStatus(r.id, s)}
                      className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                    >
                      → {t.statusWord[s] ?? s}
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
