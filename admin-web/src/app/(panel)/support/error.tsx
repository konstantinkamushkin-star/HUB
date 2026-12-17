"use client";

import { useEffect } from "react";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import type { PublicLang } from "@/lib/public-copy";

const ROUTE_ERROR: Record<PublicLang, { title: string; body: string; retry: string }> = {
  ru: {
    title: "Не удалось открыть «Поддержку»",
    body: "Обновите страницу. Если экран снова пустой, попробуйте ещё раз чуть позже.",
    retry: "Повторить",
  },
  en: {
    title: "Could not open Support",
    body: "Refresh the page. If it stays blank, try again in a moment.",
    retry: "Try again",
  },
  es: {
    title: "No se pudo abrir Soporte",
    body: "Actualiza la página. Si sigue en blanco, inténtalo de nuevo dentro de un momento.",
    retry: "Reintentar",
  },
  de: {
    title: "Support konnte nicht geöffnet werden",
    body: "Lade die Seite neu. Wenn sie leer bleibt, versuche es gleich noch einmal.",
    retry: "Erneut versuchen",
  },
  fr: {
    title: "Impossible d’ouvrir l’assistance",
    body: "Actualisez la page. Si elle reste vide, réessayez dans un instant.",
    retry: "Réessayer",
  },
  zh: {
    title: "无法打开支持",
    body: "请刷新页面。如果仍然空白，请稍后再试。",
    retry: "重试",
  },
  ar: {
    title: "تعذر فتح الدعم",
    body: "حدّث الصفحة. إذا بقيت فارغة، أعد المحاولة بعد قليل.",
    retry: "إعادة المحاولة",
  },
};

/**
 * Ошибка на /support — с инлайн-стилями, чтобы не «белый лист» без CSS.
 */
export default function SupportRouteError({
  error,
  reset,
}: {
  error: Error & { digest?: string };
  reset: () => void;
}) {
  const { lang } = usePublicLocale();
  const t = ROUTE_ERROR[lang];

  useEffect(() => {
    console.error("admin-web /support error:", error);
  }, [error]);

  const bg = "#09090b";
  const fg = "#e4e4e7";
  const muted = "#a1a1aa";

  return (
    <div
      style={{
        minHeight: "50vh",
        backgroundColor: bg,
        color: fg,
        fontFamily: "system-ui, sans-serif",
        padding: 24,
      }}
    >
      <h1 style={{ fontSize: "1.125rem", fontWeight: 600, margin: "0 0 12px" }}>
        {t.title}
      </h1>
      <p style={{ fontSize: "0.875rem", color: muted, margin: "0 0 16px", maxWidth: 480 }}>
        {t.body}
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
    </div>
  );
}
