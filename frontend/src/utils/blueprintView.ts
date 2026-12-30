import type { BlueprintPort, Edge } from '../types/blueprint';
import { alongEdge } from './blueprintPorts';

/** What the preview of a blueprint shows, apart from the painting itself. */

export type EntityKind = 'machine' | 'belt' | 'underground' | 'splitter' | 'inserter' | 'pipe' | 'beacon' | 'turret' | 'wall' | 'mine' | 'roboport' | 'store' | 'offer' | 'order' | 'heat' | 'accumulator' | 'rail' | 'locomotive' | 'wagon' | 'other';

export function entityKind(name: string, isMachine: boolean): EntityKind {
  if (isMachine) return 'machine';
  if (name.endsWith('splitter')) return 'splitter';
  if (name.endsWith('underground-belt')) return 'underground';
  if (name.endsWith('transport-belt')) return 'belt';
  if (name.endsWith('-rail') || name.startsWith('curved-rail')) return 'rail';
  if (name === 'locomotive') return 'locomotive';
  if (name.endsWith('-wagon')) return 'wagon';
  if (name.includes('inserter')) return 'inserter';
  if (name === 'heat-pipe') return 'heat';
  if (name === 'accumulator') return 'accumulator';
  if (name.startsWith('pipe') || name === 'pump') return 'pipe';
  if (name === 'roboport') return 'roboport';
  if (name.endsWith('passive-provider') || name === 'passive-provider-chest') return 'offer';
  if (name.endsWith('chest-requester') || name === 'requester-chest') return 'order';
  if (name === 'storage-chest' || name === 'logistic-chest-storage') return 'store';
  if (name.endsWith('turret')) return 'turret';
  if (name === 'stone-wall' || name === 'gate') return 'wall';
  if (name === 'land-mine') return 'mine';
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
  edge: Edge;
  /** Middle of the icon along the edge, in pixels. */
  at: number;
  /** Tiles of the belts or pipes that the icon stands for. */
  ports: BlueprintPort[];
}

/** One icon for neighbouring ports with the same item, moved along the edge as little as possible so that icons do not overlap. */
export function portLabels(ports: BlueprintPort[], edge: Edge, tile: number, spacing: number): PortLabel[] {
  const labels: PortLabel[] = [];
  for (const port of ports.filter((candidate) => candidate.edge === edge).sort((a, b) => alongEdge(a) - alongEdge(b))) {
    const last = labels.at(-1);
    if (last?.itemId === port.itemId) last.ports.push(port);
    else labels.push({ itemId: port.itemId, edge, at: 0, ports: [port] });
  }

  /** Icons that touch form a row centred over their ports. */
  const rows: { labels: PortLabel[]; middle: number }[] = [];
  const half = (row: PortLabel[]) => ((row.length - 1) * spacing) / 2;
  for (const label of labels) {
    const [first = 0, last = first] = [label.ports[0], label.ports.at(-1)].map((port) => port && alongEdge(port));
    let row = { labels: [label], middle: ((first + last + 1) / 2) * tile };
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
  return rows.flatMap((row) => row.labels.map((label, number) => ({ ...label, at: row.middle - half(row.labels) + number * spacing })));
}

/** Where an icon or a line is painted, that many pixels beyond the edge of the blueprint. */
export function beyondEdge(edge: Edge, at: number, beyond: number, size: Size): [x: number, y: number] {
  if (edge === 'NORTH') return [at, -beyond];
  if (edge === 'SOUTH') return [at, size.height + beyond];
  return edge === 'WEST' ? [-beyond, at] : [size.width + beyond, at];
}

/** Tiles between a port and the edge on which it continues. */
export function depthOf({ x, y, edge }: BlueprintPort, content: Size): number {
  if (edge === 'NORTH') return y;
  if (edge === 'SOUTH') return content.height - y - 1;
  return edge === 'WEST' ? x : content.width - x - 1;
}
