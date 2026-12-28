import { describe, expect, it } from 'vitest';
import { factoryTypeOf } from './startUp';

describe('factoryTypeOf', () => {
  it('tells mini factories from other main buses', () => {
    expect(factoryTypeOf('MAIN_BUS', { style: 'FACTORIES' })).toBe('FACTORIES');
    expect(factoryTypeOf('MAIN_BUS', { style: undefined })).toBe('MAIN_BUS');
  });

  it('ignores a style of packs that the factory does not use', () => {
    expect(factoryTypeOf('COMPACT', { style: 'FACTORIES' })).toBe('COMPACT');
    expect(factoryTypeOf('MAIN_BUS', undefined)).toBe('MAIN_BUS');
  });
});
