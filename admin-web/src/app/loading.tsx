"use client";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { siteChromeCopy } from "@/lib/site-chrome-copy";

/** Пока грузится сегмент — без Tailwind остаётся читаемый тёмный экран. */
export default function AppLoading() {
  const { lang } = usePublicLocale();
  const t = siteChromeCopy(lang);
  return (
    <div
      style={{
        minHeight: "100vh",
        backgroundColor: "#09090b",
        color: "#a1a1aa",
        display: "flex",
        alignItems: "center",
        justifyContent: "center",
        fontFamily: "system-ui, sans-serif",
      }}
    >
      {t.loading}
    </div>
  );
}
