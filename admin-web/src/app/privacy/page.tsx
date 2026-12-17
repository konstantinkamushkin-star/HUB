import type { Metadata } from "next";
import { headers } from "next/headers";
import { PrivacyView } from "@/components/legal/LocalizedLegal";
import { langFromAccept, siteChromeCopy } from "@/lib/site-chrome-copy";

export async function generateMetadata(): Promise<Metadata> {
  const t = siteChromeCopy(langFromAccept((await headers()).get("accept-language")));
  return { title: t.privacyTitle, description: t.privacyDescription };
}

export default function PrivacyPage() {
  return <PrivacyView />;
}
