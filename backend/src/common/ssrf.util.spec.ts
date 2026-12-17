import { BadRequestException } from '@nestjs/common';
import { assertFetchableUrl, assertGoogleSheetFetchUrl } from './ssrf.util';

describe('ssrf.util', () => {
  it('allows public https URLs', () => {
    expect(assertFetchableUrl('https://example.com/a').hostname).toBe(
      'example.com',
    );
  });

  it('blocks private hosts', () => {
    expect(() => assertFetchableUrl('http://127.0.0.1/x')).toThrow(
      BadRequestException,
    );
    expect(() => assertFetchableUrl('http://10.0.0.5/x')).toThrow(
      BadRequestException,
    );
    expect(() => assertFetchableUrl('http://169.254.169.254/latest')).toThrow(
      BadRequestException,
    );
  });

  it('restricts catalog import to Google Sheets hosts', () => {
    expect(
      assertGoogleSheetFetchUrl(
        'https://docs.google.com/spreadsheets/d/abc/export?format=csv',
      ).hostname,
    ).toBe('docs.google.com');
    expect(() =>
      assertGoogleSheetFetchUrl('https://evil.example/sheet.csv'),
    ).toThrow(BadRequestException);
  });
});
