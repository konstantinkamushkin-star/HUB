"use client";

import { LegalShell } from "@/components/legal/LegalShell";
import { DiveHubAgreementContent } from "@/components/legal/DiveHubAgreementContent";
import { DiveHubPrivacyContent } from "@/components/legal/DiveHubPrivacyContent";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import {
  AGREEMENT_I18N,
  PRIVACY_I18N,
  type LegalBlock,
  type LegalLang,
} from "@/lib/legal-i18n";

function RichText({ text }: { text: string }) {
  const email = "p-t.msib@yandex.ru";
  const parts = text.split(email);
  if (parts.length === 1) return text;
  return (
    <>
      {parts.map((part, index) => (
        <span key={index}>
          {part}
          {index < parts.length - 1 ? (
            <a
              className="text-sky-600 underline hover:text-sky-700"
              href={`mailto:${email}`}
            >
              {email}
            </a>
          ) : null}
        </span>
      ))}
    </>
  );
}

function Blocks({ blocks }: { blocks: LegalBlock[] }) {
  return (
    <>
      {blocks.map((block, index) => {
        if (block.k === "h") {
          return <h2 key={index}>{block.v}</h2>;
        }
        if (block.k === "ul") {
          return (
            <ul key={index}>
              {block.v.map((item, itemIndex) => (
                <li key={itemIndex}>{item}</li>
              ))}
            </ul>
          );
        }
        return (
          <p key={index} className={block.muted ? "text-sm text-slate-500" : undefined}>
            <RichText text={block.v} />
          </p>
        );
      })}
    </>
  );
}

export function PrivacyView() {
  const { lang } = usePublicLocale();
  if (lang === "ru") {
    return (
      <LegalShell title="Политика конфиденциальности DiveHub">
        <DiveHubPrivacyContent />
      </LegalShell>
    );
  }
  const copy = PRIVACY_I18N[lang as LegalLang];
  return (
    <LegalShell title={copy.title}>
      <Blocks blocks={copy.blocks} />
    </LegalShell>
  );
}

export function AgreementView() {
  const { lang } = usePublicLocale();
  if (lang === "ru") {
    return (
      <LegalShell title="Пользовательское соглашение DiveHub">
        <DiveHubAgreementContent />
      </LegalShell>
    );
  }
  const copy = AGREEMENT_I18N[lang as LegalLang];
  return (
    <LegalShell title={copy.title}>
      <Blocks blocks={copy.blocks} />
    </LegalShell>
  );
}
