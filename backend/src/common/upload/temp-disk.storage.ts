import { diskStorage, type StorageEngine } from 'multer';
import { randomUUID } from 'crypto';
import * as fs from 'fs';
import * as os from 'os';
import * as path from 'path';

/**
 * Multer disk storage under OS temp — avoids buffering large multiparts in RAM.
 * Callers must unlink `file.path` after processing (see `unlinkQuiet`).
 */
export function createTempDiskStorage(
  subdir = 'divehub-uploads',
): StorageEngine {
  const dest = path.join(os.tmpdir(), subdir);
  fs.mkdirSync(dest, { recursive: true });
  return diskStorage({
    destination: (_req, _file, cb) => {
      try {
        fs.mkdirSync(dest, { recursive: true });
        cb(null, dest);
      } catch (e) {
        cb(e as Error, dest);
      }
    },
    filename: (_req, file, cb) => {
      const ext = path.extname(file.originalname || '').slice(0, 16);
      cb(null, `${randomUUID()}${ext}`);
    },
  });
}

export async function unlinkQuiet(
  filePath: string | undefined | null,
): Promise<void> {
  if (!filePath) {
    return;
  }
  try {
    await fs.promises.unlink(filePath);
  } catch {
    // already removed / never written
  }
}
