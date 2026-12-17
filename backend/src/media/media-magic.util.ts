import { BadRequestException } from '@nestjs/common';
import { open as fsOpen } from 'node:fs/promises';

/**
 * Magic-byte sniff for partner proofs (and similar uploads).
 * Extension alone is not enough — reject polyglots / renamed junk.
 */
export function assertProofMagicBytes(
  head: Buffer,
  ext: string,
): void {
  const norm = ext.toLowerCase() === '.jpeg' ? '.jpg' : ext.toLowerCase();
  if (!head.length) {
    throw new BadRequestException('Empty proof file');
  }

  if (norm === '.jpg') {
    // JPEG SOI
    if (head.length >= 3 && head[0] === 0xff && head[1] === 0xd8 && head[2] === 0xff) {
      return;
    }
    throw new BadRequestException('File content is not a valid JPEG');
  }

  if (norm === '.png') {
    const png = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
    if (head.length >= 8 && head.subarray(0, 8).equals(png)) {
      return;
    }
    throw new BadRequestException('File content is not a valid PNG');
  }

  if (norm === '.webp') {
    // RIFF....WEBP
    if (
      head.length >= 12 &&
      head.subarray(0, 4).toString('ascii') === 'RIFF' &&
      head.subarray(8, 12).toString('ascii') === 'WEBP'
    ) {
      return;
    }
    throw new BadRequestException('File content is not a valid WEBP');
  }

  if (norm === '.pdf') {
    // Allow optional leading whitespace / UTF-8 BOM before %PDF
    const sample = head.subarray(0, Math.min(head.length, 1024)).toString('latin1');
    if (/%PDF-/i.test(sample)) {
      return;
    }
    throw new BadRequestException('File content is not a valid PDF');
  }

  throw new BadRequestException('Unsupported proof type');
}

/** Accept JPEG/PNG/WebP by sniffing; returns matched extension. */
export function assertImageMagicBytes(head: Buffer): '.jpg' | '.png' | '.webp' {
  for (const ext of ['.jpg', '.png', '.webp'] as const) {
    try {
      assertProofMagicBytes(head, ext);
      return ext;
    } catch {
      // try next
    }
  }
  throw new BadRequestException('File content is not a valid JPEG/PNG/WebP image');
}

/** ISO BMFF (mp4/mov/m4a): size + 'ftyp' brand box near the start. */
function assertIsoBmffMagicBytes(head: Buffer, label: string): void {
  if (head.length >= 8 && head.subarray(4, 8).toString('ascii') === 'ftyp') {
    return;
  }
  throw new BadRequestException(`File content is not a valid ${label}`);
}

/**
 * Sniff upload bytes against the claimed extension for general media uploads.
 * Images/PDF reuse proof rules; mp4/mov/m4a require an ISO BMFF `ftyp` box.
 */
export function assertUploadMagicBytes(head: Buffer, ext: string): void {
  const norm = ext.toLowerCase() === '.jpeg' ? '.jpg' : ext.toLowerCase();
  if (norm === '.jpg' || norm === '.png' || norm === '.webp' || norm === '.pdf') {
    assertProofMagicBytes(head, norm);
    return;
  }
  if (norm === '.mp4') {
    assertIsoBmffMagicBytes(head, 'MP4');
    return;
  }
  if (norm === '.mov') {
    assertIsoBmffMagicBytes(head, 'MOV');
    return;
  }
  if (norm === '.m4a') {
    assertIsoBmffMagicBytes(head, 'M4A');
    return;
  }
  throw new BadRequestException('Unsupported media type');
}

/** Read the first `bytes` from a buffer or on-disk multer path. */
export async function readUploadHead(
  source: { buffer?: Buffer; path?: string },
  bytes = 32,
): Promise<Buffer> {
  if (source.buffer?.length) {
    return source.buffer.subarray(0, Math.min(bytes, source.buffer.length));
  }
  const filePath = source.path?.trim();
  if (!filePath) {
    throw new BadRequestException('Empty proof file');
  }
  const fh = await fsOpen(filePath, 'r');
  try {
    const buf = Buffer.alloc(bytes);
    const { bytesRead } = await fh.read(buf, 0, bytes, 0);
    if (bytesRead <= 0) {
      throw new BadRequestException('Empty proof file');
    }
    return buf.subarray(0, bytesRead);
  } finally {
    await fh.close();
  }
}
