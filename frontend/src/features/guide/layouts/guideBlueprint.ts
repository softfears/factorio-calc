import { buildingsOf, type Building, type GuideLayout, type Heading } from './guideLayout';

const QUARTERS: Record<Heading, number> = { n: 0, e: 1, s: 2, w: 3 };
const SMALL_POLE_REACH = 7.5;
/** Copper wire of a pole in the game's `defines.wire_connector_id`. */
const COPPER = 5;

type Wire = [from: number, to: number];

/** Joins every pole to the nearest one that is already connected. */
function wiresBetween(buildings: Building[]): Wire[] {
  const waiting = buildings.flatMap((building, index) => (building.kind === 'pole' ? [{ building, index }] : []));
  const connected = waiting.splice(0, 1);
  const wires: Wire[] = [];
  while (waiting.length > 0) {
    const pairs = waiting.flatMap((pole) =>
      connected.map((other) => ({ pole, other, distance: Math.hypot(pole.building.x - other.building.x, pole.building.y - other.building.y) })),
    );
    const nearest = pairs.reduce((best, pair) => (pair.distance < best.distance ? pair : best));
    if (nearest.distance > SMALL_POLE_REACH) throw new Error('A pole is too far from the others');
    wires.push([nearest.other.index, nearest.pole.index]);
    connected.push(...waiting.splice(waiting.indexOf(nearest.pole), 1));
  }
  return wires;
}

/** The version of the game as one number of 64 bits. As text, because it is larger than any exact number in JavaScript. */
function versionNumber(gameVersion: string): string {
  const parts = gameVersion.split('.').map(Number);
  return [0, 1, 2, 3].reduce((version, at) => version * 65536n + BigInt(parts[at] ?? 0), 0n).toString();
}

/** @see https://wiki.factorio.com/Blueprint_string_format */
export function blueprintJson(layout: GuideLayout, gameVersion: string): string {
  const isModern = !gameVersion.startsWith('1.');
  const buildings = buildingsOf(layout);
  const wires = wiresBetween(buildings);
  const entities = buildings.map((building, index) => {
    const { kind, name, x, y, width, height, heading, splitter, recipeId } = building;
    // The game names the side from which an inserter takes.
    const quarters = (QUARTERS[heading] + (kind === 'inserter' ? 2 : 0)) % 4;
    const neighbours = wires.flatMap(([from, to]) => (from === index ? [to + 1] : to === index ? [from + 1] : []));
    return {
      entity_number: index + 1,
      name,
      position: { x: x + width / 2, y: y + height / 2 },
      ...(quarters > 0 && { direction: quarters * (isModern ? 4 : 2) }),
      ...(kind === 'underground-in' && { type: 'input' }),
      ...(kind === 'underground-out' && { type: 'output' }),
      ...(splitter?.inputPriority && { input_priority: splitter.inputPriority }),
      ...(splitter?.outputPriority && { output_priority: splitter.outputPriority }),
      ...(splitter?.filter && { filter: isModern ? { name: splitter.filter, quality: 'normal', comparator: '=' } : splitter.filter }),
      ...(recipeId && { recipe: recipeId }),
      ...(!isModern && neighbours.length > 0 && { neighbours }),
    };
  });
  const blueprint = {
    item: 'blueprint',
    label: layout.name,
    icons: [...new Set(buildings.map(({ name }) => name))].slice(0, 4).map((name, at) => ({ index: at + 1, signal: { type: 'item', name } })),
    entities,
    ...(isModern && { wires: wires.map(([from, to]) => [from + 1, COPPER, to + 1, COPPER]) }),
  };
  return JSON.stringify({ blueprint }).replace(/\}$/, '').replace(/\}$/, `,"version":${versionNumber(gameVersion)}}}`);
}

/** Text that the game imports. */
export async function blueprintText(layout: GuideLayout, gameVersion: string): Promise<string> {
  const packed = new Blob([blueprintJson(layout, gameVersion)]).stream().pipeThrough(new CompressionStream('deflate'));
  const bytes = new Uint8Array(await new Response(packed).arrayBuffer());
  return `0${btoa(Array.from(bytes, (byte) => String.fromCharCode(byte)).join(''))}`;
}
