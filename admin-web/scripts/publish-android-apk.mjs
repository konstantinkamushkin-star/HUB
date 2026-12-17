import { createHash } from "node:crypto";
import { mkdir, readFile, stat, writeFile } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const projectRoot = path.resolve(__dirname, "..");
const repoRoot = path.resolve(projectRoot, "..");

const sourceApkArg = process.argv[2];
const defaultSourceApk = path.resolve(projectRoot, "../DiveHubAndroid/app/release/app-release.apk");
const sourceApk = sourceApkArg ? path.resolve(process.cwd(), sourceApkArg) : defaultSourceApk;

const publicDir = path.resolve(projectRoot, "public/download");
const targetApkName = "divehub-android-latest.apk";
const targetApkPath = path.join(publicDir, targetApkName);
const targetShaPath = `${targetApkPath}.sha256`;
const targetMetaPath = path.join(publicDir, "android-latest.json");
const gradlePath = path.resolve(repoRoot, "DiveHubAndroid/app/build.gradle.kts");

function formatBytes(bytes) {
  const units = ["B", "KB", "MB", "GB"];
  let value = bytes;
  let unitIndex = 0;
  while (value >= 1024 && unitIndex < units.length - 1) {
    value /= 1024;
    unitIndex += 1;
  }
  return `${value.toFixed(unitIndex === 0 ? 0 : 2)} ${units[unitIndex]}`;
}

async function readGradleVersions() {
  try {
    const gradle = await readFile(gradlePath, "utf8");
    const versionName = gradle.match(/versionName\s*=\s*"([^"]+)"/)?.[1];
    const versionCodeRaw = gradle.match(/versionCode\s*=\s*(\d+)/)?.[1];
    const versionCode = versionCodeRaw ? Number(versionCodeRaw) : undefined;
    return {
      versionName: versionName || undefined,
      versionCode: Number.isFinite(versionCode) ? versionCode : undefined,
    };
  } catch {
    return {};
  }
}

async function publish() {
  const sourceBuffer = await readFile(sourceApk);
  const checksum = createHash("sha256").update(sourceBuffer).digest("hex");
  const apkStats = await stat(sourceApk);
  const versions = await readGradleVersions();

  await mkdir(publicDir, { recursive: true });
  await writeFile(targetApkPath, sourceBuffer);
  await writeFile(targetShaPath, `${checksum}  ${targetApkName}\n`);

  const metadata = {
    file: targetApkName,
    bytes: apkStats.size,
    sizeHuman: formatBytes(apkStats.size),
    sha256: checksum,
    publishedAtUtc: new Date().toISOString(),
    ...versions,
  };
  await writeFile(targetMetaPath, `${JSON.stringify(metadata, null, 2)}\n`);

  console.log(`APK published: ${targetApkPath}`);
  console.log(`SHA256: ${checksum}`);
  if (versions.versionName) {
    console.log(`Version: ${versions.versionName} (${versions.versionCode ?? "?"})`);
  }
  console.log(`Metadata: ${targetMetaPath}`);
}

publish().catch((error) => {
  console.error("Failed to publish APK.");
  console.error(error instanceof Error ? error.message : error);
  process.exitCode = 1;
});
