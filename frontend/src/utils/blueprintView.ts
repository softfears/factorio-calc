import type { BlueprintPort } from '../types/blueprint';

/** What the preview of a blueprint shows, apart from the painting itself. */

export type EntityKind = 'machine' | 'belt' | 'underground' | 'splitter' | 'inserter' | 'pipe' | 'beacon' | 'other';

export function entityKind(name: string, isMachine: boolean): EntityKind {
  if (isMachine) return 'machine';
  if (name.endsWith('splitter')) return 'splitter';
  if (name.endsWith('underground-belt')) return 'underground';
  if (name.endsWith('transport-belt')) return 'belt';
  if (name.includes('inserter')) return 'inserter';
  if (name.startsWith('pipe') || name === 'pump') return 'pipe';
  return name === 'beacon' ? 'beacon' : 'other';
}

/** Muted versions of the colours that belts have in the game. */
const TIERS = [
  { prefix: 'fast-', color: '#a3473f' },
  { prefix: 'express-', color: '#3f7ba6' },
  { prefix: 'turbo-', color: '#6f9440' },
];
const BASIC_TIER = '#a3812f';

/** Colour of a belt, an underground belt or a splitter. */
export const beltColor = (name: string) => TIERS.find(({ prefix }) => name.startsWith(prefix))?.color ?? BASIC_TIER;

export const LARGEST_TILE = 32;
/** A blueprint that does not fit is shown at least this large and scrolled. */
const READABLE_TILE = 8;
const LARGEST_START = 22;

export interface Size {
  width: number;
  height: number;
}

/** Pixels per tile with which everything is in sight. */
export const fittingTile = (content: Size, frame: Size) => Math.min(LARGEST_START, frame.width / content.width, frame.height / content.height);

/** Pixels per tile at first: everything if it stays readable, otherwise the full width from the top. */
export const startingTile = (content: Size, frame: Size) =>
  Math.max(fittingTile(content, frame), Math.min(READABLE_TILE, frame.width / content.width));

export interface PortLabel {
  itemId: string;
  /** Middle of the icon, in pixels. */
  x: number;
  /** Tiles of the belts or pipes that the icon stands for. */
  ports: BlueprintPort[];
}

/** One icon for neighbouring ports with the same item, moved sideways as little as possible so that icons do not overlap. */
export function portLabels(ports: BlueprintPort[], isInput: boolean, tile: number, spacing: number): PortLabel[] {
  const labels: PortLabel[] = [];
  for (const port of ports.filter((candidate) => candidate.isInput === isInput).sort((a, b) => a.x - b.x)) {
    const last = labels.at(-1);
    if (last?.itemId === port.itemId) last.ports.push(port);
    else labels.push({ itemId: port.itemId, x: 0, ports: [port] });
  }

  /** Icons that touch form a row centred over their ports. */
  const rows: { labels: PortLabel[]; middle: number }[] = [];
  const half = (row: PortLabel[]) => ((row.length - 1) * spacing) / 2;
  for (const label of labels) {
    const [first, last] = [label.ports[0], label.ports.at(-1)];
    let row = { labels: [label], middle: (((first?.x ?? 0) + (last?.x ?? 0) + 1) / 2) * tile };
    for (let before = rows.at(-1); before && before.middle + half(before.labels) + spacing > row.middle - half(row.labels); before = rows.at(-1)) {
      rows.pop();
      const count = before.labels.length + row.labels.length;
      row = {
        labels: [...before.labels, ...row.labels],
        middle: (before.middle * before.labels.length + row.middle * row.labels.length) / count,
      };
    }
    rows.push(row);
  }
  return rows.flatMap((row) => row.labels.map((label, at) => ({ ...label, x: row.middle - half(row.labels) + at * spacing })));
}
