"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { usePublicLocale } from "@/components/landing/PublicLocale";
import { ADMIN_LOGIN_PATH } from "@/lib/adminLoginPath";
import { panelCopy } from "@/lib/panel-copy";
import {
  canAccessAdminPanel,
  clearSession,
  getStoredUser,
  probeSession,
} from "@/lib/auth";

export function AuthGate({ children }: { children: React.ReactNode }) {
  const router = useRouter();
  const { lang } = usePublicLocale();
  const [ready, setReady] = useState(false);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const ok = await probeSession();
      if (cancelled) return;
      if (!ok) {
        router.replace(ADMIN_LOGIN_PATH);
        return;
      }
      const user = getStoredUser();
      if (user && !canAccessAdminPanel(user.role)) {
        await clearSession();
        if (!cancelled) router.replace(ADMIN_LOGIN_PATH);
        return;
      }
      setReady(true);
    })();
    return () => {
      cancelled = true;
    };
  }, [router]);

  if (!ready) {
    return (
      <div
        className="flex min-h-screen items-center justify-center bg-zinc-950 text-zinc-400"
        style={{
          minHeight: "100vh",
          backgroundColor: "#09090b",
          color: "#a1a1aa",
          fontFamily: "system-ui, sans-serif",
        }}
      >
        {panelCopy(lang).loading}
      </div>
    );
  }

  return <>{children}</>;
}
