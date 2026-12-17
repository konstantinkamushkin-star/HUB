"use client";

import Link from "next/link";
import { usePublicLocale } from "@/components/landing/PublicLocale";

export function PublicBackLink({ href = "/" }: { href?: string }) {
  const { copy, lang } = usePublicLocale();
  const arrow = lang === "ar" ? "→" : "←";
  return (
    <Link href={href} className="text-sm font-medium text-sky-600 hover:text-sky-700">
      {arrow} {copy.backHome}
    </Link>
  );
}
