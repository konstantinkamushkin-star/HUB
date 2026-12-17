"use client";

import { usePublicLocale } from "@/components/landing/PublicLocale";

type Props = {
  ready: boolean;
  fileName: string;
  versionLabel: string | null;
  sha256: string | null;
  sizeHuman: string | null;
  publishedAtUtc: string | null;
};

export function DownloadAndroidView({
  ready,
  fileName,
  versionLabel,
  sha256,
  sizeHuman,
  publishedAtUtc,
}: Props) {
  const { copy } = usePublicLocale();

  return (
    <main
      style={{
        minHeight: "100vh",
        background:
          "radial-gradient(1200px 600px at 10% -10%, rgba(14,165,233,0.18), transparent 55%), radial-gradient(900px 500px at 100% 0%, rgba(2,132,199,0.12), transparent 50%), #061018",
        color: "#f1f5f9",
        fontFamily: "ui-sans-serif, system-ui, -apple-system, Segoe UI, sans-serif",
        padding: "40px 20px 64px",
      }}
    >
      <div style={{ margin: "0 auto", maxWidth: 720 }}>
        <p
          style={{
            margin: 0,
            letterSpacing: "0.14em",
            textTransform: "uppercase",
            fontSize: 12,
            color: "#7dd3fc",
            fontWeight: 600,
          }}
        >
          DiveHub
        </p>
        <h1 style={{ margin: "10px 0 0", fontSize: 36, lineHeight: 1.1, fontWeight: 700 }}>
          Android APK
        </h1>
        <p style={{ marginTop: 14, color: "#94a3b8", lineHeight: 1.55, maxWidth: 520 }}>
          {ready ? copy.apkReady : copy.apkMissing}
        </p>

        {ready ? (
          <a
            href={`/download/${fileName}`}
            style={{
              display: "inline-block",
              marginTop: 22,
              borderRadius: 10,
              background: "#0284c7",
              color: "#fff",
              fontWeight: 700,
              textDecoration: "none",
              padding: "14px 22px",
              boxShadow: "0 10px 30px rgba(2,132,199,0.35)",
            }}
          >
            {copy.apkDownload}
            {versionLabel ? ` · ${versionLabel}` : ""}
          </a>
        ) : (
          <p style={{ marginTop: 22, color: "#94a3b8", fontWeight: 600 }}>{copy.apkUnavailable}</p>
        )}

        <div
          style={{
            marginTop: 28,
            borderTop: "1px solid rgba(148,163,184,0.22)",
            paddingTop: 18,
            color: "#cbd5e1",
            fontSize: 14,
            lineHeight: 1.5,
          }}
        >
          <p style={{ margin: 0 }}>
            SHA-256:{" "}
            {sha256 ? (
              <code style={{ wordBreak: "break-all", color: "#e2e8f0" }}>{sha256}</code>
            ) : (
              <span>{copy.apkShaMissing}</span>
            )}
          </p>
          {sizeHuman ? (
            <p style={{ marginTop: 8 }}>
              {copy.apkSize}: {sizeHuman}
            </p>
          ) : null}
          {publishedAtUtc ? (
            <p style={{ marginTop: 8 }}>
              {copy.apkPublished}: {publishedAtUtc}
            </p>
          ) : null}
          {ready ? (
            <p style={{ marginTop: 8 }}>
              {copy.apkChecksum}:{" "}
              <a href={`/download/${fileName}.sha256`} style={{ color: "#7dd3fc" }}>
                {fileName}.sha256
              </a>
            </p>
          ) : null}
        </div>
      </div>
    </main>
  );
}
