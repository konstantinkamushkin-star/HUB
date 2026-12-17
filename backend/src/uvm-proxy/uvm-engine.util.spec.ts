import { BadRequestException } from '@nestjs/common';
import { assertAllowedUvmEngine } from './uvm-engine.util';

describe('assertAllowedUvmEngine', () => {
  it('allows known engines', () => {
    expect(assertAllowedUvmEngine('ai2')).toBe('ai2');
    expect(assertAllowedUvmEngine('Seathru')).toBe('seathru');
  });

  it('rejects unexpected engines (upstream load amp)', () => {
    expect(() => assertAllowedUvmEngine('evil')).toThrow(BadRequestException);
    expect(() => assertAllowedUvmEngine('../admin')).toThrow(
      BadRequestException,
    );
  });
});
