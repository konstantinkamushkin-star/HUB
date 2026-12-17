/**
 * One-shot: move historical chat_messages.attachments that still live under
 * flat `uploads/private/user-media/<uuid>` (or legacy public media) into
 * `uploads/private/user-media/chat/` so GET requires cid + JWT participant.
 * Rewrites public `/api/media/files/...` URLs to canonical private paths.
 *
 * Runtime also migrate-on-read in ChatService.listMessages; this script
 * closes the rest without waiting for every thread to be opened.
 *
 * Usage:
 *   node scripts/migrate-chat-attachments-to-chat-scope.cjs --dry-run
 *   node scripts/migrate-chat-attachments-to-chat-scope.cjs --apply
 *   node scripts/migrate-chat-attachments-to-chat-scope.cjs --apply --limit=50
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

function extractMediaName(rawUrl, prefix) {
  const raw = String(rawUrl || '').trim();
  if (!raw) return null;
  let pathname = raw;
  try {
    if (/^https?:\/\//i.test(raw)) {
      pathname = new URL(raw).pathname || '';
    } else {
      pathname = raw.split(/[?#]/)[0];
    }
  } catch {
    return null;
  }
  const idx = pathname.indexOf(prefix);
  if (idx === -1) return null;
  const name = pathname.slice(idx + prefix.length).split(/[?#]/)[0];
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

async function ensureChatScoped(mediaDir, privateDir, chatDir, filename, dryRun) {
  await fsp.mkdir(chatDir, { recursive: true });
  const chatPath = path.join(chatDir, filename);
  const flatPath = path.join(privateDir, filename);
  const publicPath = path.join(mediaDir, filename);
  const signedPublicPath = path.join(mediaDir, 's', filename);

  const chatExists = fs.existsSync(chatPath);
  if (chatExists) {
    return { alreadyChat: true, moved: false, source: 'chat' };
  }
  if (dryRun) {
    const sources = [];
    if (fs.existsSync(flatPath)) sources.push('flat');
    if (fs.existsSync(signedPublicPath)) sources.push('public-s');
    if (fs.existsSync(publicPath)) sources.push('public');
    return { alreadyChat: false, moved: false, source: sources[0] || 'missing' };
  }

  let src = null;
  let srcLabel = null;
  for (const [label, candidate, root] of [
    ['flat', flatPath, privateDir],
    ['public-s', signedPublicPath, path.join(mediaDir, 's')],
    ['public', publicPath, mediaDir],
  ]) {
    if (!fs.existsSync(candidate)) continue;
    try {
      const real = await assertInsideRoot(root, candidate);
      // Refuse to treat a path inside chat/ as the flat source.
      if (real.startsWith(chatDir + path.sep)) continue;
      const st = await fsp.stat(real);
      if (!st.isFile() || st.size <= 0 || st.size > MAX_BYTES) continue;
      src = real;
      srcLabel = label;
      break;
    } catch {
      // try next
    }
  }
  if (!src) {
    return { alreadyChat: false, moved: false, source: 'missing' };
  }
  try {
    await fsp.rename(src, chatPath);
  } catch {
    await fsp.copyFile(src, chatPath);
    await fsp.unlink(src);
  }
  return { alreadyChat: false, moved: true, source: srcLabel };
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
  const chatDir = path.join(privateDir, 'chat');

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

    const chatSql = `
      SELECT id, attachments
      FROM chat_messages
      WHERE attachments IS NOT NULL
      ORDER BY "createdAt" ASC
      ${opts.limit ? `LIMIT ${opts.limit}` : ''}
    `;
    const { rows: chatRows } = await client.query(chatSql);
    console.log(`Chat messages with attachments: ${chatRows.length}`);

    let candidates = 0;
    let moved = 0;
    let alreadyChat = 0;
    let rewritten = 0;
    let missing = 0;
    let failed = 0;

    for (const row of chatRows) {
      const attachments = Array.isArray(row.attachments) ? row.attachments : [];
      let changed = false;
      const next = [];
      for (const att of attachments) {
        if (!att || typeof att !== 'object') {
          next.push(att);
          continue;
        }
        const copy = { ...att };
        for (const key of ['url', 'thumbnailURL']) {
          if (copy[key] == null) continue;
          const publicName = extractMediaName(copy[key], PUBLIC_PREFIX);
          const privateName = extractMediaName(copy[key], PRIVATE_PREFIX);
          const name = publicName || privateName;
          if (!name) continue;
          candidates += 1;
          const privateUrl = `${PRIVATE_PREFIX}${name}`;
          const disk = await ensureChatScoped(
            mediaDir,
            privateDir,
            chatDir,
            name,
            opts.dryRun,
          );
          if (opts.dryRun) {
            console.log(
              `- would scope chat ${row.id}.${key}: ${copy[key]}` +
                ` (source=${disk.source}, alreadyChat=${disk.alreadyChat})`,
            );
            if (publicName || String(copy[key]).split('?')[0] !== privateUrl) {
              changed = true;
            }
            continue;
          }
          try {
            if (disk.alreadyChat) alreadyChat += 1;
            else if (disk.moved) moved += 1;
            else if (disk.source === 'missing') {
              missing += 1;
              console.log(
                `- warn chat ${row.id}.${key}: file missing, rewriting URL if needed`,
              );
            }
            if (copy[key] !== privateUrl) {
              copy[key] = privateUrl;
              changed = true;
              rewritten += 1;
            }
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
    console.log(`Parseable media refs: ${candidates}`);
    if (opts.dryRun) {
      console.log('Dry-run only, no changes made.');
    } else {
      console.log(`Moved to chat/: ${moved}`);
      console.log(`Already under chat/: ${alreadyChat}`);
      console.log(`URL rewrites: ${rewritten}`);
      console.log(`Missing file: ${missing}`);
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
