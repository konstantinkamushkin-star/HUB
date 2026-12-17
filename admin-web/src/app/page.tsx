"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { LandingView } from "@/components/landing/LandingView";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { probeSession } from "@/lib/auth";
import { siteChromeCopy } from "@/lib/site-chrome-copy";

export default function Home() {
  const router = useRouter();
  const { lang } = usePublicLocale();
  const t = siteChromeCopy(lang);
  const [checking, setChecking] = useState(true);

  useEffect(() => {
    let cancelled = false;
    void probeSession().then((ok) => {
      if (cancelled) return;
      if (ok) {
        router.replace("/dashboard");
        return;
      }
      setChecking(false);
    });
    return () => {
      cancelled = true;
    };
  }, [router]);

  /* Инлайн-фон: без CSS (битые чанки / кэш) иначе «белый экран» */
  const shellBg = "#09090b";
  const shellFg = "#a1a1aa";

  if (checking) {
    return (
      <div
        className="flex min-h-screen items-center justify-center"
        style={{
          minHeight: "100vh",
          backgroundColor: shellBg,
          color: shellFg,
          fontFamily: "system-ui, sans-serif",
        }}
      >
        {t.loading}
      </div>
    );
  }

  return <LandingView />;
}
