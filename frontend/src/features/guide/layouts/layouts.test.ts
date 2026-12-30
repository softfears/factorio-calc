import { inflateSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { BELT_LAYOUTS } from './beltLayouts';
import { blueprintJson, blueprintText } from './guideBlueprint';
import { buildingsOf, sizeOf, STEPS, type GuideLayout } from './guideLayout';
import { PRODUCTION_LAYOUTS } from './productionLayouts';

const LAYOUTS: GuideLayout[] = [...Object.values(BELT_LAYOUTS), ...Object.values(PRODUCTION_LAYOUTS)];
/** Tiles from a small pole to the edge of what it powers. */
const POLE_REACH = 2;

describe.each(LAYOUTS)('$name', (layout) => {
  const buildings = buildingsOf(layout);
  const tilesOf = ({ x, y, width, height }: (typeof buildings)[number]) =>
    Array.from({ length: width * height }, (_, at) => `${x + (at % width)},${y + Math.floor(at / width)}`);

  it('puts one building on a tile', () => {
    const tiles = buildings.flatMap(tilesOf);
    expect(new Set(tiles).size).toBe(tiles.length);
  });

  it('starts in the upper left corner and has rows of one length', () => {
    expect(Math.min(...buildings.map(({ x }) => x))).toBe(0);
    expect(Math.min(...buildings.map(({ y }) => y))).toBe(0);
    expect(new Set(layout.belts.map((row) => row.length)).size).toBe(1);
  });

  it('has an exit for every underground belt', () => {
    const exits = buildings.filter(({ kind }) => kind === 'underground-out');
    const entrances = buildings.filter(({ kind }) => kind === 'underground-in');
    expect(exits).toHaveLength(entrances.length);
    for (const { x, y, heading } of entrances) {
      const [dx, dy] = STEPS[heading];
      const reached = [1, 2, 3, 4, 5].some((step) => exits.some((exit) => exit.heading === heading && exit.x === x + dx * step && exit.y === y + dy * step));
      expect(reached).toBe(true);
    }
  });

  it('powers everything that needs electricity', () => {
    const poles = buildings.filter(({ kind }) => kind === 'pole');
    const users = buildings.filter(({ kind, name }) => kind === 'inserter' || name.startsWith('assembling-machine'));
    const isPowered = ({ x, y, width, height }: (typeof buildings)[number]) =>
      poles.some((pole) => pole.x + POLE_REACH >= x && pole.x - POLE_REACH < x + width && pole.y + POLE_REACH >= y && pole.y - POLE_REACH < y + height);
    expect(users.filter((user) => !isPowered(user))).toEqual([]);
  });

  it('marks items only on belts', () => {
    const belts = new Set(buildings.filter(({ kind }) => kind !== 'machine').flatMap(tilesOf));
    expect((layout.items ?? []).filter(({ at }) => !belts.has(at.join(',')))).toEqual([]);
  });
});

describe('blueprint text', () => {
  it('is what the game reads: a digit and compressed JSON', async () => {
    const text = await blueprintText(BELT_LAYOUTS.sorting, '2.1.28');
    expect(text[0]).toBe('0');
    const { blueprint } = JSON.parse(inflateSync(Buffer.from(text.slice(1), 'base64')).toString()) as { blueprint: { entities: object[]; label: string } };
    expect(blueprint.label).toBe('Sortowanie filtrem');
    expect(blueprint.entities).toHaveLength(buildingsOf(BELT_LAYOUTS.sorting).length);
    expect(blueprint.entities).toContainEqual({
      entity_number: 9,
      name: 'splitter',
      position: { x: 2.5, y: 1 },
      direction: 4,
      output_priority: 'right',
      filter: { name: 'copper-plate', quality: 'normal', comparator: '=' },
    });
  });

  it('follows the format of each version', () => {
    const modern = blueprintJson(PRODUCTION_LAYOUTS.circuits, '2.1.28');
    expect(modern).toContain('"version":562954250223616');
    expect(modern).toContain('"wires":[[');
    const old = blueprintJson(PRODUCTION_LAYOUTS.circuits, '1.1.110');
    expect(old).toContain('"neighbours":[');
    expect(old).not.toContain('"wires"');
  });

  it('knows the size of a layout', () => {
    expect(sizeOf(buildingsOf(BELT_LAYOUTS.balancer8))).toEqual({ width: 8, height: 19 });
  });
});
