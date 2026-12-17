import type { Metadata } from "next";
import { headers } from "next/headers";
import { Geist, Geist_Mono } from "next/font/google";
import { ChunkLoadRecovery } from "@/components/ChunkLoadRecovery";
import { PublicLocaleProvider } from "@/components/landing/PublicLocale";
import { CookieConsentBanner } from "@/components/legal/CookieConsentBanner";
import { brandingLogoUrl } from "@/lib/branding";
import { langFromAccept, siteChromeCopy } from "@/lib/site-chrome-copy";
import "./globals.css";

const geistSans = Geist({
  variable: "--font-geist-sans",
  subsets: ["latin", "cyrillic"],
});

const geistMono = Geist_Mono({
  variable: "--font-geist-mono",
  subsets: ["latin"],
});

export async function generateMetadata(): Promise<Metadata> {
  const lang = langFromAccept((await headers()).get("accept-language"));
  return {
    title: "DiveHub",
    description: siteChromeCopy(lang).metaDescription,
    icons: {
      icon: [{ url: brandingLogoUrl, type: "image/png" }],
      shortcut: brandingLogoUrl,
      apple: brandingLogoUrl,
    },
  };
}

export default async function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode;
}>) {
  const lang = langFromAccept((await headers()).get("accept-language"));
  return (
    <html lang={lang} dir={lang === "ar" ? "rtl" : "ltr"} className="scroll-smooth">
      <body
        className={`${geistSans.variable} ${geistMono.variable} antialiased`}
      >
        <ChunkLoadRecovery />
        <PublicLocaleProvider>
          {children}
          <CookieConsentBanner />
        </PublicLocaleProvider>
      </body>
    </html>
  );
}
