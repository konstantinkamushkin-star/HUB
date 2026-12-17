"use client";

import { useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet, apiRequest } from "@/lib/api";
import { adminToolsCopy } from "@/lib/admin-tools-copy";

type MergeKind = "users" | "dive-centers" | "dive-sites";
type Slot = "source" | "target";
type Hit = { id: string; label: string };
type UserHit = {
  id: string;
  email?: string | null;
  firstName?: string | null;
  lastName?: string | null;
};
type RegistryHit = {
  id: string;
  name?: string | null;
  title?: string | null;
  city?: string | null;
  country?: string | null;
};

const RECORD_ID =
  /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

function userLabel(user: UserHit): string {
  const name = [user.firstName, user.lastName].filter(Boolean).join(" ").trim();
  return name || user.email?.trim() || "—";
}

function registryLabel(row: RegistryHit): string {
  const name = row.name?.trim() || row.title?.trim() || "—";
  const place = [row.city, row.country].filter(Boolean).join(", ");
  return place ? `${name} — ${place}` : name;
}

export function MergeClient() {
  const { lang } = usePublicLocale();
  const t = adminToolsCopy(lang);
  const kinds: { id: MergeKind; label: string }[] = [
    { id: "users", label: t.kindUsers },
    { id: "dive-centers", label: t.kindCenters },
    { id: "dive-sites", label: t.kindSites },
  ];
  const [kind, setKind] = useState<MergeKind>("users");
  const [sourceId, setSourceId] = useState("");
  const [targetId, setTargetId] = useState("");
  const [sourceLabel, setSourceLabel] = useState("");
  const [targetLabel, setTargetLabel] = useState("");
  const [sourceQuery, setSourceQuery] = useState("");
  const [targetQuery, setTargetQuery] = useState("");
  const [sourceHits, setSourceHits] = useState<Hit[]>([]);
  const [targetHits, setTargetHits] = useState<Hit[]>([]);
  const [searching, setSearching] = useState<Slot | null>(null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  async function onSubmit(e: React.FormEvent) {
    e.preventDefault();
    setError(null);
    setResult(null);
    const src = sourceId.trim();
    const tgt = targetId.trim();
    const why = reason.trim();
    const sourceName = sourceLabel || src;
    const targetName = targetLabel || tgt;
    if (!src || !tgt) {
      setError(t.needIds);
      return;
    }
    if (src === tgt) {
      setError(t.sameIds);
      return;
    }
    if (why.length < 3) {
      setError(t.needReason);
      return;
    }
    if (
      !window.confirm(
        t.confirmMerge(kinds.find((k) => k.id === kind)?.label ?? kind, sourceName, targetName, why),
      )
    ) {
      return;
    }
    setBusy(true);
    try {
      const res = await apiRequest(`/admin/merge/${kind}`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          "x-admin-confirm-dangerous-action": "true",
        },
        body: JSON.stringify({ sourceId: src, targetId: tgt, reason: why }),
      });
      if (!res.ok) {
        setError(res.errorMessage || `HTTP ${res.status}`);
        return;
      }
      const label = kinds.find((k) => k.id === kind)?.label ?? kind;
      setResult(t.mergedDone(label, sourceName, targetName));
      setSourceId("");
      setTargetId("");
      setSourceLabel("");
      setTargetLabel("");
      setSourceQuery("");
      setTargetQuery("");
      setSourceHits([]);
      setTargetHits([]);
      setReason("");
    } finally {
      setBusy(false);
    }
  }

  function choose(slot: Slot, hit: Hit) {
    if (slot === "source") {
      setSourceId(hit.id);
      setSourceLabel(hit.label);
      setSourceQuery("");
      setSourceHits([]);
    } else {
      setTargetId(hit.id);
      setTargetLabel(hit.label);
      setTargetQuery("");
      setTargetHits([]);
    }
    setError(null);
  }

  async function find(slot: Slot) {
    const raw = (slot === "source" ? sourceQuery : targetQuery).trim();
    if (!raw) return;
    if (RECORD_ID.test(raw)) {
      choose(slot, { id: raw, label: raw });
      return;
    }
    setSearching(slot);
    setError(null);
    const path =
      kind === "users"
        ? `/admin/users?query=${encodeURIComponent(raw)}&limit=20`
        : `/admin/registry/${kind}?query=${encodeURIComponent(raw)}&limit=20`;
    const res = await apiGet<{ items?: Array<UserHit & RegistryHit> } | Array<UserHit & RegistryHit>>(path);
    setSearching(null);
    if (!res.ok) {
      if (slot === "source") setSourceHits([]);
      else setTargetHits([]);
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    const data = res.data;
    const rows = Array.isArray(data) ? data : (data?.items ?? []);
    const found = rows
      .filter((row) => row.id)
      .map((row) => ({
        id: row.id,
        label: kind === "users" ? userLabel(row) : registryLabel(row),
      }));
    if (found.length === 1) {
      choose(slot, found[0]);
      return;
    }
    if (slot === "source") setSourceHits(found);
    else setTargetHits(found);
    if (found.length === 0) setError(t.noRecords);
  }

  function renderPicker(slot: Slot) {
    const query = slot === "source" ? sourceQuery : targetQuery;
    const setQuery = slot === "source" ? setSourceQuery : setTargetQuery;
    const hits = slot === "source" ? sourceHits : targetHits;
    const chosenId = slot === "source" ? sourceId : targetId;
    const chosenLabel = slot === "source" ? sourceLabel : targetLabel;
    return (
      <div className="space-y-2 text-sm text-zinc-300">
        <span className="block">{slot === "source" ? t.sourceId : t.targetId}</span>
        <div className="flex gap-2">
          <input
            className={field + " mt-0"}
            value={query}
            placeholder={t.recordSearch}
            autoComplete="off"
            onChange={(e) => setQuery(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter") {
                e.preventDefault();
                void find(slot);
              }
            }}
          />
          <button
            type="button"
            disabled={searching === slot || !query.trim()}
            onClick={() => void find(slot)}
            className="shrink-0 rounded-md border border-zinc-600 px-3 py-2 text-sm text-zinc-100 hover:bg-zinc-800 disabled:opacity-50"
          >
            {searching === slot ? "…" : t.findRecord}
          </button>
        </div>
        {hits.length > 1 ? (
          <div className="flex flex-wrap gap-2">
            {hits.map((hit) => (
              <button
                key={hit.id}
                type="button"
                onClick={() => choose(slot, hit)}
                className="rounded-full border border-zinc-700 px-3 py-1 text-sm text-zinc-100 hover:bg-zinc-800"
              >
                {hit.label}
              </button>
            ))}
          </div>
        ) : null}
        {chosenId ? <p className="text-sm text-zinc-100">{chosenLabel || chosenId}</p> : null}
      </div>
    );
  }

  const field =
    "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100 outline-none focus:border-sky-500";

  return (
    <form onSubmit={onSubmit} className="max-w-xl space-y-4">
      <p className="text-sm text-amber-100/90">
        {t.mergeIntro}
      </p>

      <label className="block text-sm text-zinc-300">
        {t.mergeType}
        <select
          className={field}
          value={kind}
          onChange={(e) => {
            setKind(e.target.value as MergeKind);
            setSourceId("");
            setTargetId("");
            setSourceLabel("");
            setTargetLabel("");
            setSourceQuery("");
            setTargetQuery("");
            setSourceHits([]);
            setTargetHits([]);
          }}
        >
          {kinds.map((k) => (
            <option key={k.id} value={k.id}>
              {k.label}
            </option>
          ))}
        </select>
      </label>

      {renderPicker("source")}
      {renderPicker("target")}

      <label className="block text-sm text-zinc-300">
        {t.auditReason}
        <textarea
          className={field}
          rows={3}
          value={reason}
          onChange={(e) => setReason(e.target.value)}
          required
          minLength={3}
        />
      </label>

      {error ? (
        <p className="rounded-md border border-red-900/60 bg-red-950/40 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}
      {result ? (
        <pre className="overflow-auto rounded-md border border-emerald-900/50 bg-emerald-950/30 p-3 text-xs text-emerald-100">
          {result}
        </pre>
      ) : null}

      <button
        type="submit"
        disabled={busy || !sourceId.trim() || !targetId.trim()}
        className="rounded-md bg-rose-700 px-4 py-2 text-sm font-semibold text-white hover:bg-rose-600 disabled:opacity-50"
      >
        {busy ? t.merging : t.mergeSubmit}
      </button>
    </form>
  );
}
