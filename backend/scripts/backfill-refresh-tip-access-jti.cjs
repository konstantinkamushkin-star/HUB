/**
 * Pre-070 refresh tips have NULL access_jti, so single-device logout cannot
 * denylist the access JWT when the client omits accessToken.
 *
 * This script revokes still-active tips that lack access_jti so the next
 * login/refresh mints a tip with access_jti bound (migration 070 must be
 * applied first).
 *
 * Usage (from backend/):
 *   node scripts/backfill-refresh-tip-access-jti.cjs
 *   DRY_RUN=1 node scripts/backfill-refresh-tip-access-jti.cjs
 */
const fs = require('fs');
const path = require('path');
const { Client } = require('pg');

function loadEnv(filePath) {
  const env = {};
  if (!fs.existsSync(filePath)) return env;
  for (const line of fs.readFileSync(filePath, 'utf8').split('\n')) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq === -1) continue;
    const key = trimmed.slice(0, eq).trim();
    let val = trimmed.slice(eq + 1).trim();
    if (
      (val.startsWith('"') && val.endsWith('"')) ||
      (val.startsWith("'") && val.endsWith("'"))
    ) {
      val = val.slice(1, -1);
    }
    env[key] = val;
  }
  return env;
}

function pick(envFile, key, fallback) {
  if (process.env[key] != null && String(process.env[key]).length > 0) {
    return process.env[key];
  }
  if (envFile[key] != null && String(envFile[key]).length > 0) {
    return envFile[key];
  }
  return fallback;
}

async function main() {
  const dryRun = String(process.env.DRY_RUN || '') === '1';
  const root = path.join(__dirname, '..');
  const env = loadEnv(path.join(root, '.env'));
  const client = new Client({
    host: String(pick(env, 'DB_HOST', 'localhost') ?? 'localhost'),
    port: parseInt(String(pick(env, 'DB_PORT', '5432') ?? '5432'), 10),
    user: String(pick(env, 'DB_USERNAME', 'postgres') ?? 'postgres'),
    password: String(pick(env, 'DB_PASSWORD', '') ?? ''),
    database: String(pick(env, 'DB_DATABASE', 'divehub') ?? 'divehub'),
  });

  await client.connect();
  try {
    const col = await client.query(
      `
      SELECT 1
      FROM information_schema.columns
      WHERE table_name = 'refresh_tokens' AND column_name = 'access_jti'
      LIMIT 1
      `,
    );
    if (!col.rowCount) {
      throw new Error(
        'refresh_tokens.access_jti missing — apply migration 070 first',
      );
    }

    const countRes = await client.query(
      `
      SELECT COUNT(*)::int AS n
      FROM refresh_tokens
      WHERE access_jti IS NULL
        AND revoked_at IS NULL
        AND expires_at > NOW()
      `,
    );
    const n = countRes.rows[0]?.n ?? 0;
    console.log(`Active tips with NULL access_jti: ${n}`);
    if (n === 0) {
      console.log('Nothing to revoke.');
      return;
    }
    if (dryRun) {
      console.log('DRY_RUN=1 — no rows updated.');
      return;
    }
    const upd = await client.query(
      `
      UPDATE refresh_tokens
      SET revoked_at = NOW()
      WHERE access_jti IS NULL
        AND revoked_at IS NULL
        AND expires_at > NOW()
      `,
    );
    console.log(`Revoked ${upd.rowCount} tip(s). Users re-login/refresh for access_jti binding.`);
  } finally {
    await client.end();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
