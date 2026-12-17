"use client";

import Link from "next/link";
import { LegalShell } from "@/components/legal/LegalShell";
import { usePublicLocale } from "@/components/landing/PublicLocale";

export function FaqView() {
  const { copy } = usePublicLocale();
  return (
    <LegalShell title={copy.faqTitle}>
      <div className="space-y-8 text-slate-700">
        {copy.faqs.map((item) => (
          <section key={item.q}>
            <h2 className="text-lg font-semibold text-slate-900">{item.q}</h2>
            <p className="mt-2 leading-relaxed">{item.a}</p>
          </section>
        ))}
        <p className="pt-2 text-sm text-slate-500">
          {copy.faqDocsLead}{" "}
          <Link href="/privacy" className="text-sky-700 underline-offset-2 hover:underline">
            {copy.faqPrivacy}
          </Link>
          {" · "}
          <Link href="/agreement" className="text-sky-700 underline-offset-2 hover:underline">
            {copy.faqAgreement}
          </Link>
          {" · "}
          <Link href="/download/android" className="text-sky-700 underline-offset-2 hover:underline">
            {copy.faqAndroid}
          </Link>
        </p>
      </div>
    </LegalShell>
  );
}
