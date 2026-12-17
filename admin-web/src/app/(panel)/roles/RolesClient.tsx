"use client";

import { PanelBusy } from "@/components/panel/PanelBusy";

import { useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import { adminPeopleCopy, roleLabel } from "@/lib/admin-people-copy";

type RoleRow = {
  role: string;
  permissions: string[];
};

export function RolesClient() {
  const { lang } = usePublicLocale();
  const people = adminPeopleCopy(lang);
  const [items, setItems] = useState<RoleRow[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const res = await apiGet<RoleRow[] | { items?: RoleRow[] }>("/admin/roles");
      if (cancelled) return;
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
    })();
    return () => {
      cancelled = true;
    };
  }, []);

  if (loading) return <PanelBusy />;
  if (error) {
    return (
      <p className="rounded border border-red-900/50 bg-red-950/30 px-3 py-2 text-sm text-red-200">
        {error}
      </p>
    );
  }

  return (
    <div className="space-y-3">
      {items.map((r) => (
        <div
          key={r.role}
          className="rounded-lg border border-zinc-800 bg-zinc-900/40 p-3"
        >
          <p className="text-sm font-semibold text-white">{roleLabel(people, r.role)}</p>
          <ul className="mt-2 flex flex-wrap gap-1.5">
            {(r.permissions ?? []).map((p) => (
              <li
                key={p}
                className="rounded bg-zinc-800 px-2 py-0.5 font-mono text-[11px] text-zinc-300"
              >
                {p}
              </li>
            ))}
          </ul>
        </div>
      ))}
    </div>
  );
}
