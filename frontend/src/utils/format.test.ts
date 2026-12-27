import { describe, expect, it } from 'vitest';
import { formatNumber, formatPower, formatRate, fromUnit, parseNumber, plural } from './format';

const plain = (text: string) => text.replace(/\u00a0/g, ' ');

describe('formatting', () => {
  it('keeps small values distinguishable from zero and large ones short', () => {
    expect(formatNumber(0.0049)).toBe('0,0049');
    expect(formatNumber(2.3456)).toBe('2,35');
    expect(plain(formatNumber(12345.6))).toBe('12 346');
  });

  it('scales power units', () => {
    expect(formatPower(0)).toBe('0 W');
    expect(formatPower(155_000)).toBe('155 kW');
    expect(formatPower(13_940_000)).toBe('13,94 MW');
  });

  it('shows per-second rates in the chosen unit', () => {
    expect(formatRate(1.5, 'PER_MINUTE')).toBe('90/min');
    expect(formatRate(1.5, 'PER_SECOND')).toBe('1,5/s');
    expect(fromUnit(90, 'PER_MINUTE')).toBe(1.5);
  });

  it('uses Polish plural forms', () => {
    const machines = (count: number) => plural(count, 'maszyna', 'maszyny', 'maszyn');
    expect([1, 2, 5, 12, 22, 25].map(machines)).toEqual(['maszyna', 'maszyny', 'maszyn', 'maszyn', 'maszyny', 'maszyn']);
  });
});

describe('parseNumber', () => {
  it('accepts a comma, a dot and spaces between thousands', () => {
    expect(parseNumber('1,5')).toBe(1.5);
    expect(parseNumber('1.5')).toBe(1.5);
    expect(parseNumber('1 200')).toBe(1200);
  });

  it('rejects anything that is not a plain number', () => {
    expect(['', 'abc', '1e5', '-2', '1,2,3'].map(parseNumber)).toEqual(Array(5).fill(undefined));
  });
});
