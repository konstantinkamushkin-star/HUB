"use client";

import { useEffect, useState } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { apiGet, apiRequest } from "@/lib/api";
import { tripImportCopy } from "@/lib/trip-import-copy";

type ImportOneResult = {
  tripId: string;
  warnings: string[];
  mirroredPhotoUrls: string[];
  externalPhotoUrlsKept: string[];
  sourceUrl: string;
};

type ImportListingResult = {
  results: ImportOneResult[];
  skipped: string[];
  pickedUrls: string[];
};

type CenterOption = {
  id: string;
  name?: string | null;
  city?: string | null;
  country?: string | null;
};

export default function TripImportPage() {
  const { lang } = usePublicLocale();
  const t = tripImportCopy(lang);
  const [diveCenterId, setDiveCenterId] = useState("");
  const [centers, setCenters] = useState<CenterOption[]>([]);
  const [centersFailed, setCentersFailed] = useState(false);
  const [tripUrl, setTripUrl] = useState("");
  const [listingUrl, setListingUrl] = useState("");
  const [maxTrips, setMaxTrips] = useState(8);
  const [loadingOne, setLoadingOne] = useState(false);
  const [loadingList, setLoadingList] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [oneResult, setOneResult] = useState<ImportOneResult | null>(null);
  const [listResult, setListResult] = useState<ImportListingResult | null>(null);

  useEffect(() => {
    void (async () => {
      const res = await apiGet<{ items?: CenterOption[] } | CenterOption[]>(
        "/admin/registry/dive-centers?limit=100",
      );
      if (!res.ok) {
        setCentersFailed(true);
        return;
      }
      const data = res.data;
      const items = Array.isArray(data)
        ? data
        : Array.isArray(data?.items)
          ? data.items
          : [];
      setCenters(items.filter((center) => center.id));
      setCentersFailed(items.length === 0);
    })();
  }, []);

  const runImportOne = async () => {
    setError(null);
    setOneResult(null);
    setLoadingOne(true);
    const res = await apiRequest<ImportOneResult>("/admin/trips/import/url", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        url: tripUrl.trim(),
        diveCenterId: diveCenterId.trim(),
        maxPhotosToMirror: 6,
      }),
    });
    setLoadingOne(false);
    if (!res.ok) {
      setError(res.errorMessage || t.importError);
      return;
    }
    if (res.data) setOneResult(res.data);
  };

  const runImportListing = async () => {
    setError(null);
    setListResult(null);
    setLoadingList(true);
    const res = await apiRequest<ImportListingResult>("/admin/trips/import/listing", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({
        listingUrl: listingUrl.trim(),
        diveCenterId: diveCenterId.trim(),
        maxTrips,
      }),
    });
    setLoadingList(false);
    if (!res.ok) {
      setError(res.errorMessage || t.listError);
      return;
    }
    if (res.data) setListResult(res.data);
  };

  return (
    <div className="mx-auto max-w-3xl space-y-8">
      <div>
        <h1 className="text-xl font-semibold text-white">{t.title}</h1>
        <p className="mt-2 text-sm text-zinc-400">{t.intro}</p>
        <p className="mt-2 text-xs text-amber-200/90">{t.warning}</p>
      </div>

      <label className="block text-sm text-zinc-300">
        {t.centerId}
        {centers.length > 0 ? (
          <select
            value={diveCenterId}
            onChange={(e) => setDiveCenterId(e.target.value)}
            className="mt-1 w-full rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
          >
            <option value="">{t.chooseCenter}</option>
            {centers.map((center) => {
              const place = [center.city, center.country].filter(Boolean).join(", ");
              const label = center.name?.trim() || center.id;
              return (
                <option key={center.id} value={center.id}>
                  {place ? `${label} — ${place}` : label}
                </option>
              );
            })}
          </select>
        ) : (
          <input
            value={diveCenterId}
            onChange={(e) => setDiveCenterId(e.target.value)}
            placeholder="xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx"
            className="mt-1 w-full rounded-lg border border-zinc-700 bg-zinc-900 px-3 py-2 font-mono text-sm text-white outline-none focus:border-sky-600"
          />
        )}
        {centersFailed ? <span className="mt-1 block text-xs text-amber-200/90">{t.centersError}</span> : null}
      </label>

      {error ? (
        <div className="rounded-lg border border-red-900/50 bg-red-950/40 px-4 py-3 text-sm text-red-200">
          {error}
        </div>
      ) : null}

      <section className="space-y-3 rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
        <h2 className="text-lg font-medium text-white">{t.oneTitle}</h2>
        <p className="text-sm text-zinc-500">{t.oneHint}</p>
        <input
          value={tripUrl}
          onChange={(e) => setTripUrl(e.target.value)}
          placeholder="https://example.com/tours/red-sea-april"
          className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
        />
        <button
          type="button"
          disabled={loadingOne || !tripUrl.trim() || !diveCenterId.trim()}
          onClick={() => void runImportOne()}
          className="rounded-lg bg-sky-600 px-4 py-2 text-sm font-medium text-white hover:bg-sky-500 disabled:opacity-50"
        >
          {loadingOne ? t.importing : t.importOne}
        </button>
        {oneResult ? (
          <div className="space-y-2 rounded-lg border border-zinc-800 bg-zinc-950/60 p-3 text-sm text-zinc-300">
            <p>
              <span className="text-zinc-500">{t.tripId}:</span>{" "}
              <code className="text-zinc-100">{oneResult.tripId}</code>
            </p>
            <p className="text-xs text-zinc-500">{oneResult.sourceUrl}</p>
            {oneResult.warnings.length > 0 ? (
              <ul className="list-disc pl-5 text-xs text-amber-200/90">
                {oneResult.warnings.map((w) => (
                  <li key={w}>{w}</li>
                ))}
              </ul>
            ) : null}
            <p className="text-xs text-zinc-500">
              {t.photos(
                oneResult.mirroredPhotoUrls.length,
                oneResult.externalPhotoUrlsKept.length,
              )}
            </p>
          </div>
        ) : null}
      </section>

      <section className="space-y-3 rounded-xl border border-zinc-800 bg-zinc-900/40 p-4">
        <h2 className="text-lg font-medium text-white">{t.listTitle}</h2>
        <p className="text-sm text-zinc-500">{t.listHint}</p>
        <input
          value={listingUrl}
          onChange={(e) => setListingUrl(e.target.value)}
          placeholder="https://example.com/tours"
          className="w-full rounded-lg border border-zinc-700 bg-zinc-950 px-3 py-2 text-sm text-white outline-none focus:border-sky-600"
        />
        <label className="flex items-center gap-2 text-sm text-zinc-400">
          {t.maxTrips}
          <input
            type="number"
            min={1}
            max={25}
            value={maxTrips}
            onChange={(e) => setMaxTrips(Number(e.target.value))}
            className="w-20 rounded border border-zinc-700 bg-zinc-950 px-2 py-1 text-white"
          />
        </label>
        <button
          type="button"
          disabled={loadingList || !listingUrl.trim() || !diveCenterId.trim()}
          onClick={() => void runImportListing()}
          className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-500 disabled:opacity-50"
        >
          {loadingList ? t.importingList : t.importList}
        </button>
        {listResult ? (
          <div className="space-y-3 rounded-lg border border-zinc-800 bg-zinc-950/60 p-3 text-sm text-zinc-300">
            <p className="text-xs text-zinc-500">
              {t.summary(
                listResult.results.length,
                listResult.skipped.length,
                listResult.pickedUrls.length,
              )}
            </p>
            <ul className="space-y-2">
              {listResult.results.map((r) => (
                <li
                  key={r.tripId}
                  className="rounded border border-zinc-800 px-2 py-1.5 text-xs"
                >
                  <span className="text-zinc-500">{t.tripId}: </span>
                  <code className="text-zinc-100">{r.tripId}</code>
                  <span className="text-zinc-500"> · {r.sourceUrl}</span>
                </li>
              ))}
            </ul>
            {listResult.skipped.length > 0 ? (
              <p className="text-xs text-amber-200/90">
                {t.skipped(listResult.skipped.join(", "))}
              </p>
            ) : null}
          </div>
        ) : null}
      </section>
    </div>
  );
}
