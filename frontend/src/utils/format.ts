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

/** Electricity and heat are counted in MJ, so their rate per second is always shown as power in MW. */
export type DisplayUnit = RateUnit | 'MEGAWATTS';

export function secondsPerUnit(unit: DisplayUnit): number {
  return unit === 'PER_MINUTE' ? 60 : 1;
}

export function unitLabel(unit: DisplayUnit): string {
  if (unit === 'MEGAWATTS') return ' MW';
  return unit === 'PER_MINUTE' ? '/min' : '/s';
}

/** Turns the backend's per-second rate into the unit chosen in the project. */
export function toUnit(perSecond: number, unit: DisplayUnit): number {
  return perSecond * secondsPerUnit(unit);
}

export function fromUnit(amount: number, unit: DisplayUnit): number {
  return amount / secondsPerUnit(unit);
}

export function formatRate(perSecond: number, unit: DisplayUnit): string {
  if (unit === 'MEGAWATTS') return formatPower(perSecond * 1e6);
  return `${formatNumber(toUnit(perSecond, unit))}${unitLabel(unit)}`;
}

const PREFIXES = ['', 'k', 'M', 'G', 'T'] as const;

function formatScaled(amount: number, unit: 'W' | 'J'): string {
  let value = amount;
  let step = 0;
  while (Math.abs(value) >= 1000 && step < PREFIXES.length - 1) {
    value /= 1000;
    step += 1;
  }
  return `${formatNumber(value)} ${PREFIXES[step]}${unit}`;
}

export const formatPower = (watts: number) => formatScaled(watts, 'W');
export const formatEnergy = (joules: number) => formatScaled(joules, 'J');

/** Rounded to minutes, or to seconds when it is short. */
export function formatDuration(seconds: number): string {
  if (seconds < 60) return `${formatInteger(Math.ceil(seconds))} s`;
  const minutes = Math.round(seconds / 60);
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return [hours > 0 && `${formatInteger(hours)} h`, (rest > 0 || hours === 0) && `${rest} min`].filter(Boolean).join(' ');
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
