"use client";

import Link from "next/link";
import { useSearchParams } from "next/navigation";
import { useEffect, useMemo, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import { adminPeopleCopy } from "@/lib/admin-people-copy";
import { panelCopy } from "@/lib/panel-copy";

type SearchHit = {
  id?: string;
  email?: string;
  firstName?: string;
  lastName?: string;
  name?: string;
  content?: string;
  notes?: string;
  title?: string;
  locationName?: string;
  message?: string;
};

type SearchResponse = {
  users: SearchHit[];
  centers: SearchHit[];
  sites: SearchHit[];
  posts: SearchHit[];
  logs: SearchHit[];
  reports: SearchHit[];
};

function labelUser(u: SearchHit): string {
  const name = [u.firstName, u.lastName].filter(Boolean).join(" ").trim();
  if (name && u.email) return `${name} · ${u.email}`;
  return name || u.email || "—";
}

function Section({
  title,
  hrefBase,
  items,
  render,
}: {
  title: string;
  hrefBase?: string;
  items: SearchHit[];
  render: (item: SearchHit) => string;
}) {
  if (!items.length) return null;
  return (
    <section className="space-y-2">
      <h2 className="text-sm font-semibold uppercase tracking-wide text-zinc-400">
        {title}{" "}
        <span className="font-normal text-zinc-600">({items.length})</span>
      </h2>
      <ul className="divide-y divide-zinc-800 overflow-hidden rounded-lg border border-zinc-800">
        {items.map((item, i) => {
          const text = render(item);
          const id = item.id;
          const inner = (
            <span className="block px-3 py-2 text-sm text-zinc-200 hover:bg-zinc-900/60">
              <span className="block truncate">{text}</span>
              {id ? (
                <span className="mt-0.5 block font-mono text-[11px] text-zinc-500">
                  {id}
                </span>
              ) : null}
            </span>
          );
          return (
            <li key={id ?? `${title}-${i}`}>
              {hrefBase && id ? (
                <Link href={`${hrefBase}${id}`}>{inner}</Link>
              ) : (
                inner
              )}
            </li>
          );
        })}
      </ul>
    </section>
  );
}

export function SearchClient() {
  const params = useSearchParams();
  const { lang } = usePublicLocale();
  const t = adminPeopleCopy(lang);
  const nav = panelCopy(lang).nav;
  const query = params.get("query") ?? "";
  const [data, setData] = useState<SearchResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (query.trim().length < 2) {
      setData(null);
      setError(null);
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setError(null);
    void (async () => {
      const res = await apiGet<SearchResponse>(
        `/admin/search?query=${encodeURIComponent(query)}&limit=20`,
      );
      if (cancelled) return;
      setLoading(false);
      if (!res.ok) {
        setData(null);
        setError(res.errorMessage ?? t.errorStatus(res.status));
        return;
      }
      setData(res.data);
    })();
    return () => {
      cancelled = true;
    };
  }, [query, t]);

  const empty = useMemo(() => {
    if (!data) return true;
    return (
      !data.users.length &&
      !data.centers.length &&
      !data.sites.length &&
      !data.posts.length &&
      !data.logs.length &&
      !data.reports.length
    );
  }, [data]);

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold text-white">{t.searchTitle}</h1>
      <p className="text-sm text-zinc-500">
        {t.query}{" "}
        <span className="text-zinc-300">{query.trim() || "—"}</span>
        {loading ? ` ${t.loadingMark}` : ""}
      </p>
      {query.trim().length > 0 && query.trim().length < 2 ? (
        <p className="text-sm text-amber-400">{t.minChars}</p>
      ) : null}
      {error ? (
        <p className="text-sm text-rose-400" role="alert">
          {error}
        </p>
      ) : null}
      {data && !empty ? (
        <div className="grid gap-4 lg:grid-cols-2">
          <Section
            title={nav["/users"]}
            hrefBase="/users?highlight="
            items={data.users}
            render={labelUser}
          />
          <Section
            title={nav["/dive-centers"]}
            items={data.centers}
            render={(c) => c.name || "—"}
          />
          <Section
            title={nav["/dive-sites"]}
            items={data.sites}
            render={(s) => s.name || "—"}
          />
          <Section
            title={t.posts}
            items={data.posts}
            render={(p) => (p.content || "").slice(0, 120) || "—"}
          />
          <Section
            title={t.logs}
            items={data.logs}
            render={(l) =>
              (l.title || l.locationName || l.notes || "").slice(0, 120) || "—"
            }
          />
          <Section
            title={t.reports}
            items={data.reports}
            render={(r) =>
              (r.message || "").slice(0, 120) || "—"
            }
          />
        </div>
      ) : null}
      {data && empty && !loading ? (
        <p className="text-sm text-zinc-500">{panelCopy(lang).nothingFound}</p>
      ) : null}
      {!query.trim() ? (
        <p className="text-sm text-zinc-500">
          {t.emptySearchHint}
        </p>
      ) : null}
    </div>
  );
}
