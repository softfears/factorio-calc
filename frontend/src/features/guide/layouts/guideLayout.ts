/** Small arrangements of buildings that the guide draws and the player can copy into the game. */

export type Heading = 'n' | 'e' | 's' | 'w';
export type Side = 'left' | 'right';

/** Position of its upper left tile, before anything else is said about it. */
type At = [x: number, y: number];

export interface SplitterPart {
  at: At;
  heading: Heading;
  inputPriority?: Side;
  outputPriority?: Side;
  /** Goes to the side with the output priority; everything else goes to the other one. */
  filter?: string;
}

export interface MachinePart {
  at: At;
  machineId: string;
  /** Side in tiles. */
  size: number;
  /** Furnaces have none. */
  recipeId?: string;
}

export interface InserterPart {
  at: At;
  inserterId: string;
  /** Where it puts things. */
  towards: Heading;
}

/** Shown on the drawing only: what travels there. */
export interface CarriedItem {
  at: At;
  itemId: string;
  /** Side of the belt, seen along its direction. Both when missing. */
  lane?: Side;
}

export interface GuideLayout {
  id: string;
  name: string;
  /**
   * One character per tile. Belts are arrows: {@code ^ > v <}. A letter is an underground belt with its direction, small
   * where it goes down and capital where it comes up. A dot is not a belt.
   */
  belts: string[];
  splitters?: SplitterPart[];
  machines?: MachinePart[];
  inserters?: InserterPart[];
  /** Small electric poles. */
  poles?: At[];
  items?: CarriedItem[];
}

export type BuildingKind = 'belt' | 'underground-in' | 'underground-out' | 'splitter' | 'machine' | 'inserter' | 'pole';

export interface Building {
  kind: BuildingKind;
  name: string;
  /** Upper left tile. */
  x: number;
  y: number;
  width: number;
  height: number;
  heading: Heading;
  splitter?: SplitterPart;
  recipeId?: string;
}

const ARROWS: Record<string, Heading> = { '^': 'n', '>': 'e', v: 's', '<': 'w' };
export const STEPS: Record<Heading, [number, number]> = { n: [0, -1], e: [1, 0], s: [0, 1], w: [-1, 0] };
const isUpright = (heading: Heading) => heading === 'n' || heading === 's';

function beltAt(sign: string, x: number, y: number): Building | undefined {
  const tile = { x, y, width: 1, height: 1 };
  const arrow = ARROWS[sign];
  if (arrow) return { kind: 'belt', name: 'transport-belt', heading: arrow, ...tile };
  const lower = sign.toLowerCase();
  if (lower !== 'n' && lower !== 'e' && lower !== 's' && lower !== 'w') return undefined;
  return { kind: sign === lower ? 'underground-in' : 'underground-out', name: 'underground-belt', heading: lower, ...tile };
}

export function buildingsOf(layout: GuideLayout): Building[] {
  const belts = layout.belts.flatMap((row, y) => [...row].flatMap((sign, x) => beltAt(sign, x, y) ?? []));
  const splitters = (layout.splitters ?? []).map((splitter): Building => {
    const [x, y] = splitter.at;
    const upright = isUpright(splitter.heading);
    return { kind: 'splitter', name: 'splitter', x, y, width: upright ? 2 : 1, height: upright ? 1 : 2, heading: splitter.heading, splitter };
  });
  const machines = (layout.machines ?? []).map(
    ({ at: [x, y], machineId, size, recipeId }): Building => ({ kind: 'machine', name: machineId, x, y, width: size, height: size, heading: 'n', recipeId }),
  );
  const inserters = (layout.inserters ?? []).map(
    ({ at: [x, y], inserterId, towards }): Building => ({ kind: 'inserter', name: inserterId, x, y, width: 1, height: 1, heading: towards }),
  );
  const poles = (layout.poles ?? []).map(([x, y]): Building => ({ kind: 'pole', name: 'small-electric-pole', x, y, width: 1, height: 1, heading: 'n' }));
  return [...belts, ...splitters, ...machines, ...inserters, ...poles];
}

export function sizeOf(buildings: Building[]): { width: number; height: number } {
  return {
    width: Math.max(...buildings.map(({ x, width }) => x + width)),
    height: Math.max(...buildings.map(({ y, height }) => y + height)),
  };
}

/** Number of buildings of each kind, in the order in which they appear. */
export function partsOf(buildings: Building[]): [name: string, count: number][] {
  const counts = new Map<string, number>();
  for (const { name } of buildings) counts.set(name, (counts.get(name) ?? 0) + 1);
  return [...counts];
}
