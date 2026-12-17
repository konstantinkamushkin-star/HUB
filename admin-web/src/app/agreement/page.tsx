import type { Metadata } from "next";
import { headers } from "next/headers";
import { AgreementView } from "@/components/legal/LocalizedLegal";
import { langFromAccept, siteChromeCopy } from "@/lib/site-chrome-copy";

export async function generateMetadata(): Promise<Metadata> {
  const t = siteChromeCopy(langFromAccept((await headers()).get("accept-language")));
  return { title: t.agreementTitle, description: t.agreementDescription };
}

export default function AgreementPage() {
  return <AgreementView />;
}
