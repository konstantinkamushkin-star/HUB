"use client";

import { PanelBusy, PanelText } from "@/components/panel/PanelBusy";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { apiGet, apiRequest } from "@/lib/api";
import { adminToolsCopy } from "@/lib/admin-tools-copy";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import type { PublicLang } from "@/lib/public-copy";

const CHANNEL: Record<PublicLang, Record<string, string>> = {
  ru: { push: "На телефон", email: "Почта", sms: "SMS", in_app: "В приложении" },
  en: { push: "Push", email: "Email", sms: "SMS", in_app: "In the app" },
  es: { push: "Push", email: "Correo", sms: "SMS", in_app: "En la app" },
  de: { push: "Push", email: "E-Mail", sms: "SMS", in_app: "In der App" },
  fr: { push: "Push", email: "E-mail", sms: "SMS", in_app: "Dans l’app" },
  zh: { push: "推送", email: "邮件", sms: "短信", in_app: "应用内" },
  ar: { push: "إشعار", email: "بريد", sms: "رسالة", in_app: "داخل التطبيق" },
};

type Campaign = {
  id: string;
  channel: string;
  title: string;
  body: string;
  status: string;
  recipientCount?: number;
  createdAt?: string;
};

type Recipient = { id: string; label: string };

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

export function NotificationsClient() {
  const { lang } = usePublicLocale();
  const t = adminToolsCopy(lang);
  const rest = panelRestCopy(lang);
  const [items, setItems] = useState<Campaign[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [people, setPeople] = useState<Recipient[]>([]);
  const [query, setQuery] = useState("");
  const [hits, setHits] = useState<Recipient[]>([]);
  const [searching, setSearching] = useState(false);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<Campaign[]>("/admin/notifications/campaigns");
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      setItems([]);
    } else {
      setItems(Array.isArray(res.data) ? res.data : []);
      setError(null);
    }
    setLoading(false);
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  function addPeople(next: Recipient[]) {
    setPeople((current) => {
      const merged = [...current];
      for (const person of next) {
        if (!merged.some((row) => row.id === person.id)) merged.push(person);
      }
      return merged;
    });
    setHits([]);
  }

  async function findPeople() {
    const raw = query.trim();
    if (!raw) return;
    const parts = raw.split(/[\s,;]+/).map((part) => part.trim()).filter(Boolean);
    if (parts.length > 0 && parts.every((part) => USER_ID.test(part))) {
      addPeople(parts.map((id) => ({ id, label: id })));
      setQuery("");
      setError(null);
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
    const found = (res.data?.items ?? []).map((user) => ({
      id: user.id,
      label: personLabel(user),
    }));
    if (found.length === 1) {
      addPeople(found);
      setQuery("");
      return;
    }
    setHits(found);
    if (found.length === 0) setError(t.noUsers);
  }

  async function sendPush(e: React.FormEvent) {
    e.preventDefault();
    const ids = people.map((person) => person.id);
    if (ids.length === 0) {
      setError(t.needUser);
      return;
    }
    if (!window.confirm(t.confirmPush(ids.length))) return;
    setBusy(true);
    setError(null);
    const res = await apiRequest("/admin/notifications/campaigns", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "x-admin-confirm-dangerous-action": "true",
      },
      body: JSON.stringify({
        channel: "push",
        title: title.trim(),
        body: body.trim(),
        audience: { userIds: ids },
        reason: reason.trim(),
      }),
    });
    setBusy(false);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setTitle("");
    setBody("");
    setPeople([]);
    setQuery("");
    setHits([]);
    setReason("");
    await load();
  }

  const field =
    "mt-1 w-full rounded-md border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-zinc-100";

  return (
    <div className="space-y-6">
      <form onSubmit={sendPush} className="max-w-xl space-y-3 rounded-lg border border-zinc-800 bg-zinc-900/40 p-4">
        <p className="text-sm text-zinc-400">{t.pushOnly}</p>
        <label className="block text-sm text-zinc-300">
          {t.pushTitle}
          <input className={field} value={title} onChange={(e) => setTitle(e.target.value)} required minLength={2} />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.pushBody}
          <textarea className={field} rows={3} value={body} onChange={(e) => setBody(e.target.value)} required minLength={2} />
        </label>
        <div className="space-y-2 text-sm text-zinc-300">
          <span className="block">{t.userIds}</span>
          <div className="flex gap-2">
            <input
              className={field + " mt-0"}
              value={query}
              placeholder={t.recipientSearch}
              onChange={(e) => setQuery(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter") {
                  e.preventDefault();
                  void findPeople();
                }
              }}
            />
            <button
              type="button"
              disabled={searching || !query.trim()}
              onClick={() => void findPeople()}
              className="shrink-0 rounded-md border border-zinc-600 px-3 py-2 text-sm text-zinc-100 hover:bg-zinc-800 disabled:opacity-50"
            >
              {searching ? "…" : t.addRecipient}
            </button>
          </div>
          {hits.length > 1 ? (
            <div className="flex flex-wrap gap-2">
              {hits.map((person) => (
                <button
                  key={person.id}
                  type="button"
                  onClick={() => {
                    addPeople([person]);
                    setQuery("");
                  }}
                  className="rounded-full border border-zinc-700 px-3 py-1 text-sm text-zinc-100 hover:bg-zinc-800"
                >
                  {person.label}
                </button>
              ))}
            </div>
          ) : null}
          {people.length > 0 ? (
            <div className="flex flex-wrap gap-2">
              {people.map((person) => (
                <span
                  key={person.id}
                  className="inline-flex items-center gap-2 rounded-full bg-zinc-800 px-3 py-1 text-sm text-zinc-100"
                >
                  {person.label}
                  <button
                    type="button"
                    onClick={() => setPeople((current) => current.filter((row) => row.id !== person.id))}
                    className="text-xs text-zinc-400 hover:text-white"
                  >
                    {t.removeRecipient}
                  </button>
                </span>
              ))}
            </div>
          ) : null}
        </div>
        <label className="block text-sm text-zinc-300">
          {t.auditReason}
          <input className={field} value={reason} onChange={(e) => setReason(e.target.value)} required minLength={3} />
        </label>
        <button
          type="submit"
          disabled={busy}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {busy ? t.sending : t.sendPush}
        </button>
      </form>

      {error ? (
        <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
          {error}
        </p>
      ) : null}

      <div>
        <div className="mb-2 flex items-center justify-between">
          <h2 className="text-sm font-semibold text-zinc-300">{t.recentCampaigns}</h2>
          <button type="button" onClick={() => void load()} className="text-xs text-sky-400 hover:underline">
            <PanelText name="refresh" />
          </button>
        </div>
        {loading ? (
          <PanelBusy />
        ) : items.length === 0 ? (
          <p className="text-sm text-zinc-500">{t.campaignsEmpty}</p>
        ) : (
          <ul className="space-y-2">
            {items.slice(0, 30).map((c) => (
              <li key={c.id} className="rounded border border-zinc-800 px-3 py-2 text-sm text-zinc-300">
                <span className="font-medium text-zinc-100">{c.title}</span> ·{" "}
                {CHANNEL[lang][c.channel] ?? c.channel} ·{" "}
                {rest.statusWord[c.status] ?? c.status}
                {c.recipientCount != null ? ` · ${c.recipientCount}` : ""}
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  );
}
