import type { NextConfig } from "next";
import { execSync } from "node:child_process";

/** Видно в панели — чтобы убедиться, что на проде именно эта сборка (не старый кэш / другой каталог). */
function gitShortSha(): string {
  try {
    return execSync("git rev-parse --short HEAD", {
      encoding: "utf8",
      cwd: process.cwd(),
    }).trim();
  } catch {
    return "unknown";
  }
}

/** Прокси на Nest: app/api-proxy/[...path]/route.ts (JSON-ошибки при недоступном backend). */
const nextConfig: NextConfig = {
  env: {
    NEXT_PUBLIC_GIT_SHA: gitShortSha(),
  },
  async headers() {
    // Cookie sessions: keep CSP tight. 'unsafe-inline' still needed for Next
    // bootstrap; no 'unsafe-eval' in production.
    return [
      {
        source: "/:path*",
        headers: [
          { key: "X-Content-Type-Options", value: "nosniff" },
          { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
          { key: "X-Frame-Options", value: "DENY" },
          {
            key: "Content-Security-Policy",
            value: [
              "default-src 'self'",
              "script-src 'self' 'unsafe-inline'",
              "style-src 'self' 'unsafe-inline'",
              "img-src 'self' data: blob: https:",
              "font-src 'self' data:",
              "connect-src 'self' https: http://127.0.0.1:* http://localhost:*",
              "frame-ancestors 'none'",
              "base-uri 'self'",
              "form-action 'self'",
            ].join("; "),
          },
        ],
      },
    ];
  },
  async rewrites() {
    return {
      beforeFiles: [
        { source: "/presentation", destination: "/presentation-page" },
      ],
    };
  },
};

export default nextConfig;
