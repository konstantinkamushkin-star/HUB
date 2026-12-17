"use client";

import { useCallback, useEffect, useState } from "react";
import { useSearchParams } from "next/navigation";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet } from "@/lib/api";
import { adminOpsCopy } from "@/lib/admin-ops-copy";
import type { PublicLang } from "@/lib/public-copy";

const PLATFORM: Record<PublicLang, Record<string, string>> = {
  ru: { ios: "iOS", android: "Android", web: "Сайт" },
  en: { ios: "iOS", android: "Android", web: "Website" },
  es: { ios: "iOS", android: "Android", web: "Sitio" },
  de: { ios: "iOS", android: "Android", web: "Website" },
  fr: { ios: "iOS", android: "Android", web: "Site" },
  zh: { ios: "iOS", android: "Android", web: "网站" },
  ar: { ios: "iOS", android: "Android", web: "الموقع" },
};

type DeviceRow = {
  id: string;
  platform?: string;
  tokenMasked?: string;
  lastSeenAt?: string;
};

type DevicesResponse = {
  userId: string;
  activeSessions: number;
  devices: DeviceRow[];
};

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

export function DeviceSessionsClient() {
  const params = useSearchParams();
  const { lang } = usePublicLocale();
  const t = adminOpsCopy(lang);
  const initial = params.get("userId") ?? "";
  const [userId, setUserId] = useState(initial);
  const [matches, setMatches] = useState<UserHit[]>([]);
  const [picked, setPicked] = useState<string | null>(null);
  const [data, setData] = useState<DevicesResponse | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);

  const loadDevices = useCallback(
    async (id: string, label?: string) => {
      setLoading(true);
      setError(null);
      setMatches([]);
      const res = await apiGet<DevicesResponse>(
        `/admin/device-sessions/users/${id}/devices`,
      );
      setLoading(false);
      if (!res.ok) {
        setData(null);
        setPicked(null);
        setError(res.errorMessage ?? t.errorStatus(res.status));
        return;
      }
      setPicked(label ?? null);
      setData(res.data);
    },
    [t],
  );

  const find = useCallback(async () => {
    const query = userId.trim();
    if (!query) {
      setError(t.needUuid);
      setData(null);
      setMatches([]);
      return;
    }
    if (USER_ID.test(query)) {
      await loadDevices(query);
      return;
    }
    setLoading(true);
    setError(null);
    setData(null);
    const res = await apiGet<{ items?: UserHit[] }>(
      `/admin/users?query=${encodeURIComponent(query)}&limit=20`,
    );
    setLoading(false);
    if (!res.ok) {
      setMatches([]);
      setError(res.errorMessage ?? t.errorStatus(res.status));
      return;
    }
    const items = res.data?.items ?? [];
    if (items.length === 1) {
      const person = items[0];
      setUserId(personLabel(person));
      await loadDevices(person.id, personLabel(person));
      return;
    }
    setMatches(items);
    if (items.length === 0) setError(t.noUsers);
  }, [loadDevices, t, userId]);

  useEffect(() => {
    if (USER_ID.test(initial)) void loadDevices(initial);
  }, [initial, loadDevices]);

  return (
    <div className="space-y-4">
      <h1 className="text-xl font-semibold text-white">{t.devicesTitle}</h1>
      <p className="max-w-2xl text-sm text-zinc-400">{t.devicesHint}</p>
      <div className="flex flex-wrap gap-2">
        <input
          value={userId}
          onChange={(e) => setUserId(e.target.value)}
          placeholder={t.userUuid}
          className="min-w-[280px] flex-1 rounded-md border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-zinc-100"
        />
        <button
          type="button"
          onClick={() => void find()}
          disabled={loading}
          className="rounded-md bg-sky-600 px-4 py-2 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {loading ? "…" : t.load}
        </button>
      </div>
      {matches.length > 1 ? (
        <div className="flex flex-wrap gap-2">
          {matches.map((person) => (
            <button
              key={person.id}
              type="button"
              onClick={() => {
                setUserId(personLabel(person));
                void loadDevices(person.id, personLabel(person));
              }}
              className="rounded-full border border-zinc-700 px-3 py-1.5 text-sm text-zinc-100 hover:bg-zinc-800"
            >
              {personLabel(person)}
            </button>
          ))}
        </div>
      ) : null}
      {error ? (
        <p className="text-sm text-rose-400" role="alert">
          {error}
        </p>
      ) : null}
      {data ? (
        <div className="space-y-3">
          <p className="text-sm text-zinc-300">
            {t.user}{" "}
            <span className="font-medium text-white">{picked || "—"}</span>
            {" · "}
            {t.devicesCount}{" "}
            <span className="font-medium text-white">{data.activeSessions}</span>
          </p>
          {data.devices.length === 0 ? (
            <p className="text-sm text-zinc-500">{t.noDevices}</p>
          ) : (
            <div className="overflow-x-auto rounded-lg border border-zinc-800">
              <table className="min-w-full text-left text-sm">
                <thead className="bg-zinc-900 text-xs uppercase text-zinc-500">
                  <tr>
                    <th className="px-3 py-2 font-medium">{t.platform}</th>
                    <th className="px-3 py-2 font-medium">{t.token}</th>
                    <th className="px-3 py-2 font-medium">{t.lastSeen}</th>
                    <th className="px-3 py-2 font-medium">{t.deviceId}</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-zinc-800 text-zinc-200">
                  {data.devices.map((d) => (
                    <tr key={d.id} className="bg-zinc-950/40">
                      <td className="px-3 py-2">
                        {d.platform
                          ? (PLATFORM[lang][d.platform] ?? d.platform)
                          : "—"}
                      </td>
                      <td className="px-3 py-2 font-mono text-xs text-zinc-400">
                        {d.tokenMasked ?? "—"}
                      </td>
                      <td className="px-3 py-2 text-zinc-400">
                        {d.lastSeenAt
                          ? new Date(d.lastSeenAt).toLocaleString(lang)
                          : "—"}
                      </td>
                      <td className="px-3 py-2 font-mono text-xs text-zinc-500">
                        {d.id.slice(0, 8).toUpperCase()}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </div>
      ) : !error && matches.length === 0 ? (
        <p className="text-sm text-zinc-500">{t.enterUuid}</p>
      ) : null}
    </div>
  );
}
