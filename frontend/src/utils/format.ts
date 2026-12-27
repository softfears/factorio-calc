import type { RateUnit } from '../types/plan';

const LOCALE = 'pl-PL';

const formatters = [0, 1, 2, 3, 4].map((digits) => new Intl.NumberFormat(LOCALE, { maximumFractionDigits: digits }));

/** Large numbers need no decimals, small ones need more to stay distinguishable from zero. */
export function formatNumber(value: number): string {
  const size = Math.abs(value);
  const digits = size >= 1000 ? 0 : size >= 100 ? 1 : size >= 1 ? 2 : size >= 0.01 ? 3 : 4;
  return (formatters[digits] as Intl.NumberFormat).format(value);
}

export function formatInteger(value: number): string {
  return (formatters[0] as Intl.NumberFormat).format(value);
}

export function formatPercent(share: number): string {
  return `${(formatters[1] as Intl.NumberFormat).format(share * 100)}%`;
}

export function formatSignedPercent(share: number): string {
  return share > 0 ? `+${formatPercent(share)}` : formatPercent(share);
}

export function secondsPerUnit(unit: RateUnit): number {
  return unit === 'PER_MINUTE' ? 60 : 1;
}

export function unitLabel(unit: RateUnit): string {
  return unit === 'PER_MINUTE' ? '/min' : '/s';
}

/** Turns the backend's per-second rate into the unit chosen in the project. */
export function toUnit(perSecond: number, unit: RateUnit): number {
  return perSecond * secondsPerUnit(unit);
}

export function fromUnit(amount: number, unit: RateUnit): number {
  return amount / secondsPerUnit(unit);
}

export function formatRate(perSecond: number, unit: RateUnit): string {
  return `${formatNumber(toUnit(perSecond, unit))}${unitLabel(unit)}`;
}

const POWER_UNITS = ['W', 'kW', 'MW', 'GW', 'TW'] as const;

export function formatPower(watts: number): string {
  let value = watts;
  let step = 0;
  while (Math.abs(value) >= 1000 && step < POWER_UNITS.length - 1) {
    value /= 1000;
    step += 1;
  }
  return `${formatNumber(value)} ${POWER_UNITS[step]}`;
}

export function formatDate(iso: string): string {
  return new Intl.DateTimeFormat(LOCALE, { dateStyle: 'medium', timeStyle: 'short' }).format(new Date(iso));
}

/** Polish plural: 1 maszyna, 2 maszyny, 5 maszyn. */
export function plural(count: number, one: string, few: string, many: string): string {
  const lastTwo = count % 100;
  const last = count % 10;
  if (count === 1) return one;
  return last >= 2 && last <= 4 && (lastTwo < 12 || lastTwo > 14) ? few : many;
}

/** Reads a number typed with a comma or a dot. Returns `undefined` when the text is not a number. */
export function parseNumber(text: string): number | undefined {
  const normalized = text.replace(/[\s\u00a0]/g, '').replace(',', '.');
  if (!/^\d*\.?\d+$|^\d+\.$/.test(normalized)) return undefined;
  return Number(normalized);
}
