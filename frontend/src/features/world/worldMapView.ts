import type { MachineState, MapMachine, Place, WorldMap } from '../../types/world';

/** What the map of a world shows, apart from the painting itself. */

export const STATES: Record<MachineState, { label: string; hint: string; color: string }> = {
  working: { label: 'Pracuje', hint: 'produkuje', color: '#1fa187' },
  starved: { label: 'Czeka na składniki', hint: 'brakuje składników', color: '#e2574c' },
  noPower: { label: 'Bez energii', hint: 'brakuje prądu albo paliwa', color: '#c4951c' },
  blocked: { label: 'Pełne wyjście', hint: 'nikt nie odbiera produktu, więc na razie nie jest potrzebna', color: '#6d8fe8' },
  idle: { label: 'Nieużywana', hint: 'wyłączona, bez receptury albo bez rudy', color: '#6b7278' },
};
export const STATE_ORDER = Object.keys(STATES) as MachineState[];

const OTHER = '#3b4045';
const KINDS: [RegExp, string][] = [
  [/belt|splitter/, '#5b5243'],
  [/rail|train-stop/, '#565c63'],
  [/pipe|pump|storage-tank/, '#3d6478'],
  [/inserter|pole|lamp|combinator|speaker/, '#4d535a'],
  [/wall|gate/, '#2f3337'],
  [/solar|accumulator|generator|boiler|reactor|heat/, '#57506f'],
];

/** Muted colours, so that the states of machines stand out. */
export function buildingColor({ type }: { type: string }): string {
  return KINDS.find(([pattern]) => pattern.test(type))?.[1] ?? OTHER;
}

export interface Box {
  left: number;
  top: number;
  right: number;
  bottom: number;
}

/** Pixels per tile and the tile in the middle of the picture. */
export interface View {
  scale: number;
  x: number;
  y: number;
}

export interface Frame {
  width: number;
  height: number;
}

const SMALLEST_SCALE = 0.05;
const LARGEST_SCALE = 40;
/** Close enough to recognise single machines, with some surroundings. */
const CLOSE_SCALE = 12;

const clampScale = (scale: number) => Math.min(LARGEST_SCALE, Math.max(SMALLEST_SCALE, scale));

export function boundsOf(boxes: { x: number; y: number; width: number; height: number }[]): Box | undefined {
  if (boxes.length === 0) return undefined;
  const box = { left: Infinity, top: Infinity, right: -Infinity, bottom: -Infinity };
  for (const { x, y, width, height } of boxes) {
    box.left = Math.min(box.left, x);
    box.top = Math.min(box.top, y);
    box.right = Math.max(box.right, x + width);
    box.bottom = Math.max(box.bottom, y + height);
  }
  return box;
}

/** Shows the whole box, not closer than single machines need. */
export function fit(box: Box, { width, height }: Frame, margin = 24): View {
  const scale = Math.min((width - 2 * margin) / (box.right - box.left), (height - 2 * margin) / (box.bottom - box.top), CLOSE_SCALE);
  return { scale: clampScale(scale), x: (box.left + box.right) / 2, y: (box.top + box.bottom) / 2 };
}

/** Places of a finding with a few tiles around them. */
export const boxAround = (places: Place[]) => boundsOf(places.map(({ x, y }) => ({ x: x - 6, y: y - 6, width: 12, height: 12 })));

export const toTile = (view: View, { width, height }: Frame, at: Place): Place => ({
  x: view.x + (at.x - width / 2) / view.scale,
  y: view.y + (at.y - height / 2) / view.scale,
});

/** Zooms so that the tile under the pointer stays under it. */
export function zoomAt(view: View, frame: Frame, at: Place, factor: number): View {
  const scale = clampScale(view.scale * factor);
  const tile = toTile(view, frame, at);
  return { scale, x: tile.x - (at.x - frame.width / 2) / scale, y: tile.y - (at.y - frame.height / 2) / scale };
}

export function machineAt(machines: MapMachine[], { x, y }: Place): MapMachine | undefined {
  return machines.find((machine) => x >= machine.x && y >= machine.y && x < machine.x + machine.width && y < machine.y + machine.height);
}

/** Rectangles of one surface grouped by colour, which spares the canvas most of its work. */
export function layersOf(map: WorldMap, surface: number): { color: string; boxes: Float32Array }[] {
  const colors = map.names.map(buildingColor);
  const grouped = new Map<string, number[]>();
  for (const [on, name, x, y, width, height] of map.drawing) {
    if (on !== surface) continue;
    const color = colors[name] ?? OTHER;
    const boxes = grouped.get(color) ?? [];
    if (boxes.length === 0) grouped.set(color, boxes);
    boxes.push(x, y, width, height);
  }
  return [...grouped].map(([color, boxes]) => ({ color, boxes: new Float32Array(boxes) }));
}

/** Text that the game's chat turns into a link to the place. */
export const gameLink = ({ x, y }: Place, surfaceName: string) => `[gps=${Math.round(x)},${Math.round(y)},${surfaceName}]`;
