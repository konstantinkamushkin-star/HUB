"use client";

import { useEffect } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { siteChromeCopy } from "@/lib/site-chrome-copy";

export default function Error({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  const { lang } = usePublicLocale();
  const t = siteChromeCopy(lang);

  useEffect(() => {
    console.error("admin-web route error:", error);
  }, [error]);

  return (
    <div className="flex min-h-screen flex-col items-center justify-center gap-4 bg-zinc-950 px-6 text-center text-zinc-100">
      <h1 className="text-lg font-semibold">{t.pageErrorTitle}</h1>
      <p className="max-w-md text-sm text-zinc-400">{t.pageErrorBody}</p>
      <button
        type="button"
        className="rounded-lg bg-sky-600 px-4 py-2 text-sm font-medium text-white hover:bg-sky-500"
        onClick={() => reset()}
      >
        {t.retry}
      </button>
    </div>
  );
}
