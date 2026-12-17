/**
 * One-shot: move historical partner ownership proofs from public media
 * (`uploads/media` + `/api/media/files/...`) into private storage
 * (`uploads/private/partner-proofs` + `/api/v1/partner-registrations/proofs/...`)
 * and update `admin_verification_requests.documents.proofDocumentUrl`.
 *
 * Usage:
 *   node scripts/migrate-legacy-partner-proofs.cjs --dry-run
 *   node scripts/migrate-legacy-partner-proofs.cjs --apply
 *   node scripts/migrate-legacy-partner-proofs.cjs --apply --limit=50
 *
 * Reads backend/.env (DB_*). Explicit environment variables take precedence.
 * UPLOADS_ROOT overrides the default `<backend>/uploads` directory.
 */
const fs = require('fs');
const fsp = require('fs/promises');
const path = require('path');
const { Client } = require('pg');

const PUBLIC_PREFIX = '/api/media/files/';
const PRIVATE_PREFIX = '/api/v1/partner-registrations/proofs/';
const PROOF_NAME_RE =
  /^([a-f0-9-]{36}\.(jpe?g|png|webp|pdf))$/i;
const MAX_PROOF_BYTES = 15 * 1024 * 1024;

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

function pick(fileEnv, key, fallback) {
  if (process.env[key] != null && String(process.env[key]).length > 0) {
    return process.env[key];
  }
  if (fileEnv[key] != null && String(fileEnv[key]).length > 0) {
    return fileEnv[key];
  }
  return fallback;
}

function parseArgs(argv) {
  const opts = { apply: false, dryRun: false, limit: 0 };
  for (const arg of argv) {
    if (arg === '--apply') opts.apply = true;
    else if (arg === '--dry-run') opts.dryRun = true;
    else if (arg.startsWith('--limit=')) {
      const n = parseInt(arg.split('=')[1], 10);
      if (Number.isFinite(n) && n > 0) opts.limit = n;
    }
  }
  if (!opts.apply) opts.dryRun = true;
  return opts;
}

/** Extract UUID proof filename from relative or absolute media/private URLs. */
function extractLegacyPublicProofName(rawUrl) {
  const raw = String(rawUrl || '').trim();
  if (!raw) return null;
  let pathname = raw;
  try {
    if (/^https?:\/\//i.test(raw)) {
      pathname = new URL(raw).pathname || '';
    }
  } catch {
    return null;
  }
  const idx = pathname.indexOf(PUBLIC_PREFIX);
  if (idx === -1) return null;
  const name = pathname.slice(idx + PUBLIC_PREFIX.length).split(/[?#]/)[0];
  if (!PROOF_NAME_RE.test(name)) return null;
  return name;
}

async function assertInsideRoot(rootDir, candidate) {
  const rootReal = await fsp.realpath(rootDir);
  const fileReal = await fsp.realpath(candidate);
  const prefix = rootReal.endsWith(path.sep) ? rootReal : rootReal + path.sep;
  if (fileReal !== rootReal && !fileReal.startsWith(prefix)) {
    throw new Error('path escapes media root');
  }
  return fileReal;
}

async function movePublicToPrivate(mediaDir, privateDir, filename) {
  const src = path.join(mediaDir, filename);
  const srcReal = await assertInsideRoot(mediaDir, src);
  const st = await fsp.stat(srcReal);
  if (!st.isFile() || st.size <= 0) {
    throw new Error('missing or empty file');
  }
  if (st.size > MAX_PROOF_BYTES) {
    throw new Error(`file too large (${st.size} bytes)`);
  }
  await fsp.mkdir(privateDir, { recursive: true });
  const dest = path.join(privateDir, filename);
  try {
    await fsp.rename(srcReal, dest);
  } catch {
    await fsp.copyFile(srcReal, dest);
    await fsp.unlink(srcReal);
  }
  return dest;
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const root = path.join(__dirname, '..');
  const fileEnv = loadEnv(path.join(root, '.env'));
  const uploadsRoot = path.resolve(
    String(pick(fileEnv, 'UPLOADS_ROOT', path.join(root, 'uploads'))),
  );
  const mediaDir = path.join(uploadsRoot, 'media');
  const privateDir = path.join(uploadsRoot, 'private', 'partner-proofs');

  const client = new Client({
    host: String(pick(fileEnv, 'DB_HOST', 'localhost') ?? 'localhost'),
    port: parseInt(String(pick(fileEnv, 'DB_PORT', '5432') ?? '5432'), 10),
    user: String(pick(fileEnv, 'DB_USERNAME', 'postgres') ?? 'postgres'),
    password: String(pick(fileEnv, 'DB_PASSWORD', '') ?? ''),
    database: String(pick(fileEnv, 'DB_DATABASE', 'divehub') ?? 'divehub'),
  });

  await client.connect();
  try {
    console.log(
      `DB: ${client.user}@${client.host}:${client.port}/${client.database}`,
    );
    console.log(`Mode: ${opts.dryRun ? 'DRY-RUN' : 'APPLY'}`);
    console.log(`Uploads: ${uploadsRoot}`);
    if (opts.limit) console.log(`Limit: ${opts.limit}`);

    const sql = `
      SELECT id, documents->>'proofDocumentUrl' AS proof_url
      FROM admin_verification_requests
      WHERE documents->>'proofDocumentUrl' IS NOT NULL
        AND (
          documents->>'proofDocumentUrl' LIKE $1
          OR documents->>'proofDocumentUrl' LIKE $2
        )
      ORDER BY "createdAt" ASC
      ${opts.limit ? `LIMIT ${opts.limit}` : ''}
    `;
    const { rows } = await client.query(sql, [
      `${PUBLIC_PREFIX}%`,
      `%${PUBLIC_PREFIX}%`,
    ]);

    let candidates = 0;
    let migrated = 0;
    let skippedMissing = 0;
    let skippedAlreadyPrivateOnDisk = 0;
    let failed = 0;

    console.log(`Rows matching public media proof URL: ${rows.length}`);

    for (const row of rows) {
      const name = extractLegacyPublicProofName(row.proof_url);
      if (!name) {
        console.log(`- skip ${row.id}: unparseable url=${row.proof_url}`);
        continue;
      }
      candidates += 1;
      const privateUrl = `${PRIVATE_PREFIX}${name}`;
      const publicPath = path.join(mediaDir, name);
      const privatePath = path.join(privateDir, name);
      const publicExists = fs.existsSync(publicPath);
      const privateExists = fs.existsSync(privatePath);

      if (opts.dryRun) {
        console.log(
          `- would migrate ${row.id}: ${row.proof_url} → ${privateUrl}` +
            ` (public=${publicExists ? 'yes' : 'no'}, private=${privateExists ? 'yes' : 'no'})`,
        );
        continue;
      }

      try {
        await client.query('BEGIN');

        if (publicExists) {
          await movePublicToPrivate(mediaDir, privateDir, name);
        } else if (privateExists) {
          skippedAlreadyPrivateOnDisk += 1;
          console.log(
            `- db-only update ${row.id}: file already private, rewriting URL`,
          );
        } else {
          skippedMissing += 1;
          console.log(
            `- warn ${row.id}: file missing on disk, still rewriting URL to private path`,
          );
        }

        const upd = await client.query(
          `
            UPDATE admin_verification_requests
            SET documents = jsonb_set(
              COALESCE(documents, '{}'::jsonb),
              '{proofDocumentUrl}',
              to_jsonb($1::text),
              true
            )
            WHERE id = $2
          `,
          [privateUrl, row.id],
        );
        if (upd.rowCount !== 1) {
          throw new Error(`update affected ${upd.rowCount} rows`);
        }

        await client.query('COMMIT');
        migrated += 1;
        console.log(`- migrated ${row.id} → ${privateUrl}`);
      } catch (e) {
        await client.query('ROLLBACK').catch(() => {});
        failed += 1;
        console.error(
          `- FAIL ${row.id}: ${e instanceof Error ? e.message : String(e)}`,
        );
      }
    }

    console.log('---');
    console.log(`Parseable candidates: ${candidates}`);
    if (opts.dryRun) {
      console.log('Dry-run only, no changes made.');
    } else {
      console.log(`Migrated: ${migrated}`);
      console.log(`Already on private disk (URL rewrite): ${skippedAlreadyPrivateOnDisk}`);
      console.log(`Missing file (URL rewrite): ${skippedMissing}`);
      console.log(`Failed: ${failed}`);
    }
  } finally {
    await client.end();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
