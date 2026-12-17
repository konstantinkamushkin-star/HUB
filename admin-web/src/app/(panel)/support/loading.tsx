"use client";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { panelCopy } from "@/lib/panel-copy";

export default function SupportLoading() {
  const { lang } = usePublicLocale();
  return (
    <div
      style={{
        minHeight: "40vh",
        backgroundColor: "#09090b",
        color: "#a1a1aa",
        fontFamily: "system-ui, sans-serif",
        padding: 24,
      }}
    >
      {panelCopy(lang).loading}
    </div>
  );
}
