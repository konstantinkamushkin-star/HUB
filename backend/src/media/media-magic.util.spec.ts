import { BadRequestException } from '@nestjs/common';
import {
  assertProofMagicBytes,
  assertUploadMagicBytes,
} from './media-magic.util';

describe('assertProofMagicBytes', () => {
  it('accepts JPEG SOI', () => {
    expect(() =>
      assertProofMagicBytes(Buffer.from([0xff, 0xd8, 0xff, 0xe0]), '.jpg'),
    ).not.toThrow();
  });

  it('accepts PNG signature', () => {
    expect(() =>
      assertProofMagicBytes(
        Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
        '.png',
      ),
    ).not.toThrow();
  });

  it('accepts WEBP RIFF header', () => {
    const head = Buffer.alloc(12);
    head.write('RIFF', 0);
    head.write('WEBP', 8);
    expect(() => assertProofMagicBytes(head, '.webp')).not.toThrow();
  });

  it('accepts PDF with leading whitespace', () => {
    expect(() =>
      assertProofMagicBytes(Buffer.from('  %PDF-1.4\n'), '.pdf'),
    ).not.toThrow();
  });

  it('rejects renamed executable as PDF', () => {
    expect(() =>
      assertProofMagicBytes(Buffer.from('MZ\x90\x00fake'), '.pdf'),
    ).toThrow(BadRequestException);
  });

  it('rejects JPEG bytes claimed as PNG', () => {
    expect(() =>
      assertProofMagicBytes(Buffer.from([0xff, 0xd8, 0xff, 0xe0]), '.png'),
    ).toThrow(BadRequestException);
  });
});

describe('assertUploadMagicBytes', () => {
  it('accepts ISO BMFF ftyp as MP4', () => {
    const head = Buffer.alloc(12);
    head.writeUInt32BE(12, 0);
    head.write('ftyp', 4, 'ascii');
    head.write('isom', 8, 'ascii');
    expect(() => assertUploadMagicBytes(head, '.mp4')).not.toThrow();
  });

  it('rejects junk claimed as MP4', () => {
    expect(() =>
      assertUploadMagicBytes(Buffer.from('not-an-mp4-file!!'), '.mp4'),
    ).toThrow(BadRequestException);
  });
});
