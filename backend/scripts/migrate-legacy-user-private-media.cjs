/**
 * One-shot: move historical user avatars, chat attachments, and cert-card
 * images from public media (`uploads/media` + `/api/media/files/...`) into
 * private user-media (`uploads/private/user-media` + `/api/media/private/...`)
 * and rewrite DB URLs to the canonical private path (no ?exp=&sig=).
 *
 * Does NOT touch feed / dive-log / trip / dive-site explore photos.
 *
 * Usage:
 *   node scripts/migrate-legacy-user-private-media.cjs --dry-run
 *   node scripts/migrate-legacy-user-private-media.cjs --apply
 *   node scripts/migrate-legacy-user-private-media.cjs --apply --limit=50
 *
 * Reads backend/.env (DB_*). Explicit environment variables take precedence.
 * UPLOADS_ROOT overrides the default `<backend>/uploads` directory.
 */
const fs = require('fs');
const fsp = require('fs/promises');
const path = require('path');
const { Client } = require('pg');

const PUBLIC_PREFIX = '/api/media/files/';
const PRIVATE_PREFIX = '/api/media/private/';
const MEDIA_NAME_RE =
  /^([a-f0-9-]{36}\.(jpe?g|png|webp|pdf|mp4|mov|m4a))$/i;
const MAX_BYTES = 250 * 1024 * 1024;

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

function extractPublicMediaName(rawUrl) {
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
  if (!MEDIA_NAME_RE.test(name)) return null;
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
  if (st.size > MAX_BYTES) {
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

async function ensureFilePrivate(mediaDir, privateDir, filename, dryRun) {
  const publicPath = path.join(mediaDir, filename);
  const privatePath = path.join(privateDir, filename);
  const publicExists = fs.existsSync(publicPath);
  const privateExists = fs.existsSync(privatePath);
  if (dryRun) {
    return { publicExists, privateExists, moved: false };
  }
  if (publicExists) {
    await movePublicToPrivate(mediaDir, privateDir, filename);
    return { publicExists: true, privateExists, moved: true };
  }
  return { publicExists: false, privateExists, moved: false };
}

async function main() {
  const opts = parseArgs(process.argv.slice(2));
  const root = path.join(__dirname, '..');
  const fileEnv = loadEnv(path.join(root, '.env'));
  const uploadsRoot = path.resolve(
    String(pick(fileEnv, 'UPLOADS_ROOT', path.join(root, 'uploads'))),
  );
  const mediaDir = path.join(uploadsRoot, 'media');
  const privateDir = path.join(uploadsRoot, 'private', 'user-media');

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

    let candidates = 0;
    let migrated = 0;
    let skippedMissing = 0;
    let skippedAlreadyPrivateOnDisk = 0;
    let failed = 0;

    // --- avatars ---
    const avatarSql = `
      SELECT id, "avatarUrl" AS url
      FROM users
      WHERE "avatarUrl" IS NOT NULL
        AND (
          "avatarUrl" LIKE $1
          OR "avatarUrl" LIKE $2
        )
      ORDER BY id ASC
      ${opts.limit ? `LIMIT ${opts.limit}` : ''}
    `;
    const { rows: avatarRows } = await client.query(avatarSql, [
      `${PUBLIC_PREFIX}%`,
      `%${PUBLIC_PREFIX}%`,
    ]);
    console.log(`Avatar rows with public media URL: ${avatarRows.length}`);

    for (const row of avatarRows) {
      const name = extractPublicMediaName(row.url);
      if (!name) {
        console.log(`- skip avatar ${row.id}: unparseable url=${row.url}`);
        continue;
      }
      candidates += 1;
      const privateUrl = `${PRIVATE_PREFIX}${name}`;
      const disk = await ensureFilePrivate(
        mediaDir,
        privateDir,
        name,
        opts.dryRun,
      );
      if (opts.dryRun) {
        console.log(
          `- would migrate avatar ${row.id}: ${row.url} → ${privateUrl}` +
            ` (public=${disk.publicExists ? 'yes' : 'no'}, private=${disk.privateExists ? 'yes' : 'no'})`,
        );
        continue;
      }
      try {
        if (!disk.publicExists && disk.privateExists) {
          skippedAlreadyPrivateOnDisk += 1;
        } else if (!disk.publicExists && !disk.privateExists) {
          skippedMissing += 1;
          console.log(
            `- warn avatar ${row.id}: file missing on disk, still rewriting URL`,
          );
        }
        await client.query(
          `UPDATE users SET "avatarUrl" = $1 WHERE id = $2`,
          [privateUrl, row.id],
        );
        migrated += 1;
        console.log(`- migrated avatar ${row.id} → ${privateUrl}`);
      } catch (e) {
        failed += 1;
        console.error(
          `- FAIL avatar ${row.id}: ${e instanceof Error ? e.message : String(e)}`,
        );
      }
    }

    // --- cert cards ---
    const certSql = `
      SELECT id, card_image_url AS url
      FROM user_certifications
      WHERE card_image_url IS NOT NULL
        AND (
          card_image_url LIKE $1
          OR card_image_url LIKE $2
        )
      ORDER BY id ASC
      ${opts.limit ? `LIMIT ${opts.limit}` : ''}
    `;
    const { rows: certRows } = await client.query(certSql, [
      `${PUBLIC_PREFIX}%`,
      `%${PUBLIC_PREFIX}%`,
    ]);
    console.log(`Cert-card rows with public media URL: ${certRows.length}`);

    for (const row of certRows) {
      const name = extractPublicMediaName(row.url);
      if (!name) {
        console.log(`- skip cert ${row.id}: unparseable url=${row.url}`);
        continue;
      }
      candidates += 1;
      const privateUrl = `${PRIVATE_PREFIX}${name}`;
      const disk = await ensureFilePrivate(
        mediaDir,
        privateDir,
        name,
        opts.dryRun,
      );
      if (opts.dryRun) {
        console.log(
          `- would migrate cert ${row.id}: ${row.url} → ${privateUrl}` +
            ` (public=${disk.publicExists ? 'yes' : 'no'}, private=${disk.privateExists ? 'yes' : 'no'})`,
        );
        continue;
      }
      try {
        if (!disk.publicExists && disk.privateExists) {
          skippedAlreadyPrivateOnDisk += 1;
        } else if (!disk.publicExists && !disk.privateExists) {
          skippedMissing += 1;
          console.log(
            `- warn cert ${row.id}: file missing on disk, still rewriting URL`,
          );
        }
        await client.query(
          `UPDATE user_certifications SET card_image_url = $1 WHERE id = $2`,
          [privateUrl, row.id],
        );
        migrated += 1;
        console.log(`- migrated cert ${row.id} → ${privateUrl}`);
      } catch (e) {
        failed += 1;
        console.error(
          `- FAIL cert ${row.id}: ${e instanceof Error ? e.message : String(e)}`,
        );
      }
    }

    // --- chat attachments ---
    const chatSql = `
      SELECT id, attachments
      FROM chat_messages
      WHERE attachments IS NOT NULL
        AND attachments::text LIKE $1
      ORDER BY "createdAt" ASC
      ${opts.limit ? `LIMIT ${opts.limit}` : ''}
    `;
    const { rows: chatRows } = await client.query(chatSql, [
      `%${PUBLIC_PREFIX}%`,
    ]);
    console.log(
      `Chat messages with public media in attachments: ${chatRows.length}`,
    );

    for (const row of chatRows) {
      const attachments = Array.isArray(row.attachments)
        ? row.attachments
        : [];
      let changed = false;
      const next = [];
      for (const att of attachments) {
        if (!att || typeof att !== 'object') {
          next.push(att);
          continue;
        }
        const copy = { ...att };
        for (const key of ['url', 'thumbnailURL']) {
          const name = extractPublicMediaName(copy[key]);
          if (!name) continue;
          candidates += 1;
          const privateUrl = `${PRIVATE_PREFIX}${name}`;
          if (opts.dryRun) {
            console.log(
              `- would migrate chat ${row.id}.${key}: ${copy[key]} → ${privateUrl}`,
            );
            changed = true;
            continue;
          }
          try {
            const disk = await ensureFilePrivate(
              mediaDir,
              privateDir,
              name,
              false,
            );
            if (!disk.publicExists && disk.privateExists) {
              skippedAlreadyPrivateOnDisk += 1;
            } else if (!disk.publicExists && !disk.privateExists) {
              skippedMissing += 1;
              console.log(
                `- warn chat ${row.id}.${key}: file missing, rewriting URL`,
              );
            }
            copy[key] = privateUrl;
            changed = true;
            migrated += 1;
            console.log(`- migrated chat ${row.id}.${key} → ${privateUrl}`);
          } catch (e) {
            failed += 1;
            console.error(
              `- FAIL chat ${row.id}.${key}: ${
                e instanceof Error ? e.message : String(e)
              }`,
            );
          }
        }
        next.push(copy);
      }
      if (!opts.dryRun && changed) {
        try {
          await client.query(
            `UPDATE chat_messages SET attachments = $1::jsonb WHERE id = $2`,
            [JSON.stringify(next), row.id],
          );
        } catch (e) {
          failed += 1;
          console.error(
            `- FAIL chat row update ${row.id}: ${
              e instanceof Error ? e.message : String(e)
            }`,
          );
        }
      }
    }

    console.log('---');
    console.log(`Parseable candidates: ${candidates}`);
    if (opts.dryRun) {
      console.log('Dry-run only, no changes made.');
    } else {
      console.log(`Migrated (URL rewrites / moves): ${migrated}`);
      console.log(
        `Already on private disk (URL rewrite): ${skippedAlreadyPrivateOnDisk}`,
      );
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
