"use client";

import { usePublicLocale } from "@/components/landing/PublicLocale";
import { panelCopy, type PanelCopy } from "@/lib/panel-copy";

export function PanelText({ name }: { name: keyof PanelCopy }) {
  const { lang } = usePublicLocale();
  const value = panelCopy(lang)[name];
  return <>{typeof value === "string" ? value : null}</>;
}

export function PanelBusy({
  className = "text-sm text-zinc-500",
}: {
  className?: string;
}) {
  const { lang } = usePublicLocale();
  return <span className={className}>{panelCopy(lang).loading}</span>;
}
