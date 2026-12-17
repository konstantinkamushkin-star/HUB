import type { Metadata } from "next";
import { access, readFile } from "node:fs/promises";
import path from "node:path";
import { DownloadAndroidView } from "@/components/landing/DownloadAndroidView";

export const dynamic = "force-dynamic";

type ApkMeta = {
  file: string;
  bytes: number;
  sizeHuman: string;
  sha256: string;
  publishedAtUtc: string;
  versionName?: string;
  versionCode?: number;
};

export const metadata: Metadata = {
  title: "DiveHub Android APK",
  description: "Download the current DiveHub Android APK and check its SHA-256.",
};

async function loadApkMeta(): Promise<ApkMeta | null> {
  try {
    const metaPath = path.join(process.cwd(), "public/download/android-latest.json");
    const raw = await readFile(metaPath, "utf8");
    return JSON.parse(raw) as ApkMeta;
  } catch {
    return null;
  }
}

async function apkFileExists(fileName: string): Promise<boolean> {
  try {
    await access(path.join(process.cwd(), "public/download", fileName));
    return true;
  } catch {
    return false;
  }
}

export default async function DownloadAndroidPage() {
  const meta = await loadApkMeta();
  const fileName = meta?.file || "divehub-android-latest.apk";
  const ready = Boolean(meta?.sha256) && (await apkFileExists(fileName));
  const versionLabel = meta?.versionName
    ? `v${meta.versionName}${meta.versionCode != null ? ` (${meta.versionCode})` : ""}`
    : null;

  return (
    <DownloadAndroidView
      ready={ready}
      fileName={fileName}
      versionLabel={versionLabel}
      sha256={meta?.sha256 ?? null}
      sizeHuman={meta?.sizeHuman ?? null}
      publishedAtUtc={meta?.publishedAtUtc ?? null}
    />
  );
}
