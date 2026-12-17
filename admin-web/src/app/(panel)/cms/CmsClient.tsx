"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { useCallback, useEffect, useState } from "react";
import { panelRestCopy } from "@/lib/panel-rest-copy";
import { apiGet, apiRequest } from "@/lib/api";

type CmsPage = {
  id: string;
  slug: string;
  locale?: string | null;
  title?: string | null;
  status?: string | null;
  body?: string | null;
};

const STATUSES = ["draft", "published", "archived"] as const;

export function CmsClient() {
  const { lang } = usePublicLocale();
  const t = panelRestCopy(lang);
  const [items, setItems] = useState<CmsPage[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const [slug, setSlug] = useState("");
  const [title, setTitle] = useState("");
  const [body, setBody] = useState("");
  const [locale, setLocale] = useState("ru");

  const load = useCallback(async () => {
    setLoading(true);
    const res = await apiGet<CmsPage[] | { items?: CmsPage[] }>(
      "/admin/cms/pages?limit=100",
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
    setBusyId("create");
    const res = await apiRequest("/admin/cms/pages", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        slug: slug.trim(),
        title: title.trim(),
        body: body.trim() || undefined,
        locale: locale.trim() || "ru",
        status: "draft",
      }),
    });
    setBusyId(null);
    if (!res.ok) {
      setError(res.errorMessage || `HTTP ${res.status}`);
      return;
    }
    setSlug("");
    setTitle("");
    setBody("");
    await load();
  }

  async function setStatus(id: string, status: string) {
    const reason = window.prompt(t.pageStatusReason(status));
    if (!reason || reason.trim().length < 3) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/cms/pages/${id}`, {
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

  async function remove(id: string) {
    const reason = window.prompt(t.deletePageReason);
    if (!reason || reason.trim().length < 3) return;
    if (!window.confirm(t.deletePageConfirm)) return;
    setBusyId(id);
    const res = await apiRequest(`/admin/cms/pages/${id}`, {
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
          {t.slugLabel}
          <input
            className={field}
            value={slug}
            onChange={(e) => setSlug(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.localeLabel}
          <input
            className={field}
            value={locale}
            onChange={(e) => setLocale(e.target.value)}
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.titleLabel}
          <input
            className={field}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            required
          />
        </label>
        <label className="block text-sm text-zinc-300">
          {t.bodyLabel}
          <textarea
            className={field}
            rows={4}
            value={body}
            onChange={(e) => setBody(e.target.value)}
          />
        </label>
        <button
          type="submit"
          disabled={busyId === "create"}
          className="rounded-md bg-sky-700 px-4 py-2 text-sm font-semibold text-white hover:bg-sky-600 disabled:opacity-50"
        >
          {t.createDraft}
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
              className="rounded-lg border border-zinc-800 bg-zinc-900/40 px-3 py-2 text-sm text-zinc-200"
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                  <p className="font-medium">{p.title ?? p.slug}</p>
                  <p className="mt-1 text-xs text-zinc-500">
                    /{p.slug} · {p.locale ?? "ru"} · {p.status ? (t.statusWord[p.status] ?? p.status) : "?"}
                  </p>
                </div>
                <div className="flex flex-wrap gap-1">
                  {STATUSES.filter((s) => s !== p.status).map((s) => (
                    <button
                      key={s}
                      type="button"
                      disabled={busyId === p.id}
                      onClick={() => void setStatus(p.id, s)}
                      className="rounded bg-zinc-800 px-2 py-1 text-xs hover:bg-zinc-700 disabled:opacity-50"
                    >
                      → {t.statusWord[s] ?? s}
                    </button>
                  ))}
                  <button
                    type="button"
                    disabled={busyId === p.id}
                    onClick={() => void remove(p.id)}
                    className="rounded bg-red-900/60 px-2 py-1 text-xs text-red-100 hover:bg-red-800 disabled:opacity-50"
                  >
                    {t.delete}
                  </button>
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
