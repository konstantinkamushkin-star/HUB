"use client";

import { useEffect, useState } from "react";
import { isPublicLang, type PublicLang } from "@/lib/public-copy";
import { siteChromeCopy } from "@/lib/site-chrome-copy";

/**
 * Ошибки в корневом layout — без этого Next может показать пустой экран.
 * Должны быть собственные html и body.
 */
export default function GlobalError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  const [lang, setLang] = useState<PublicLang>("ru");
  const t = siteChromeCopy(lang);

  useEffect(() => {
    console.error("admin-web global error:", error);
    const saved = localStorage.getItem("divehub_public_lang");
    const browser = navigator.language.slice(0, 2).toLowerCase();
    const next = [saved, browser].find(isPublicLang);
    if (next) setLang(next);
  }, [error]);
  const bg = "#09090b";
  const fg = "#e4e4e7";
  const muted = "#a1a1aa";

  return (
    <html lang={lang} dir={lang === "ar" ? "rtl" : "ltr"} style={{ backgroundColor: bg }}>
      <body
        style={{
          margin: 0,
          minHeight: "100vh",
          backgroundColor: bg,
          color: fg,
          fontFamily: "system-ui, sans-serif",
          display: "flex",
          flexDirection: "column",
          alignItems: "center",
          justifyContent: "center",
          padding: 24,
          textAlign: "center",
        }}
      >
        <h1 style={{ fontSize: "1.125rem", fontWeight: 600, margin: "0 0 12px" }}>
          {t.fatalTitle}
        </h1>
        <p style={{ maxWidth: 420, fontSize: "0.875rem", color: muted, margin: "0 0 20px" }}>
          {t.fatalBody}
        </p>
        <button
          type="button"
          onClick={() => reset()}
          style={{
            border: "none",
            borderRadius: 8,
            padding: "10px 18px",
            fontSize: "0.875rem",
            fontWeight: 500,
            backgroundColor: "#0284c7",
            color: "#fff",
            cursor: "pointer",
          }}
        >
          {t.retry}
        </button>
      </body>
    </html>
  );
}
