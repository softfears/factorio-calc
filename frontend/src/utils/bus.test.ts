import { describe, expect, it } from 'vitest';
import type { FactoryLayout, LayoutNode } from '../types/layout';
import type { BusSide } from '../types/plan';
import { autoLayout } from './autoLayout';
import { branchPath, branchTracks, isBus, laneHeight, laneLengths, moveFurnaces, styleOf, turnBus, withoutBusChoices } from './bus';
import { connect, insertFragment } from './layoutEdit';
import { emptyPlan } from './plan';

const node = (id: string, part: Partial<LayoutNode>): LayoutNode => ({ id, type: 'MACHINES', recipeId: id, x: 0, y: 0, ...part });

/** Smelter feeds iron, a gear block takes iron and feeds gears, a science block takes both. */
function sample(): FactoryLayout {
  const nodes = [
    node('science', {}),
    node('gears', {}),
    node('smelter', {}),
    node('ore', { type: 'SOURCE', itemId: 'ore' }),
    node('bus/gear', { type: 'BUS', itemId: 'gear', lines: 1 }),
    node('bus/iron', { type: 'BUS', itemId: 'iron', lines: 4 }),
  ];
  const connections = [
    ['ore', 'smelter', 'ore'],
    ['smelter', 'bus/iron', 'iron'],
    ['bus/iron', 'gears', 'iron'],
    ['gears', 'bus/gear', 'gear'],
    ['bus/gear', 'science', 'gear'],
    ['bus/iron', 'science', 'iron'],
  ] as const;
  return connections.reduce<FactoryLayout>((layout, [from, to, item]) => connect(layout, from, to, item), { nodes, edges: [] });
}

const SIZE = { width: 250, height: 100 };

describe('main bus', () => {
  const layout = autoLayout(sample(), () => SIZE);
  const at = (id: string) => layout.nodes.find((candidate) => candidate.id === id) ?? node('missing', {});

  it('puts smelting before the bus and every block after its suppliers', () => {
    expect(at('smelter').x + SIZE.width).toBeLessThan(at('bus/iron').x);
    expect(at('gears').x).toBeGreaterThan(at('bus/iron').x);
    expect(at('science').x).toBeGreaterThan(at('gears').x + SIZE.width);
  });

  it('keeps blocks off the bus and separates groups of four belts', () => {
    const top = at('bus/iron').y;
    const bottom = at('bus/gear').y + laneHeight(1);
    for (const id of ['gears', 'science']) {
      expect(at(id).y > bottom || at(id).y + SIZE.height < top).toBe(true);
    }
    expect(at('bus/gear').y - top - laneHeight(4)).toBeGreaterThan(30);
  });

  it('puts blocks on the chosen side', () => {
    const chain = sample();
    const parallel = { ...chain, nodes: [...chain.nodes, node('pipes', {})] };
    const drawing = connect(parallel, 'bus/iron', 'pipes', 'iron');
    const sides = (busSide?: BusSide) => {
      const { nodes } = autoLayout(drawing, () => SIZE, busSide);
      const top = Math.min(...nodes.filter(isBus).map(({ y }) => y));
      return new Set(nodes.filter(({ id }) => ['gears', 'science', 'pipes'].includes(id)).map(({ y }) => (y < top ? 'above' : 'below')));
    };
    // The map shows the drawn bus turned by a quarter, so its right side is above.
    expect(sides('RIGHT')).toEqual(new Set(['above']));
    expect(sides('LEFT')).toEqual(new Set(['below']));
    expect(sides('BOTH').size).toBe(2);
    expect(sides()).toEqual(sides('BOTH'));
  });

  it('calculates the same for every place of the blocks', () => {
    const plan = { ...emptyPlan('space-age'), logistics: { beltId: 'fast-transport-belt', busSide: 'LEFT' as const, busDirection: 'HORIZONTAL' as const, compactness: 'LOOSE' as const, packBlockStyle: 'GRID' as const } };
    expect(withoutBusChoices(plan).logistics).toEqual({ beltId: 'fast-transport-belt' });
  });

  it('is exported with a main bus only when the drawing has one', () => {
    expect(styleOf(layout, {})).toBe('MAIN_BUS');
    expect(styleOf({ nodes: [node('gears', {})], edges: [] }, {})).toBe('COMPACT');
    expect(styleOf({ nodes: [node('gears', {})], edges: [] }, { cityBlocks: true })).toBe('CITY_BLOCKS');
  });

  it('ends all lanes behind the last block', () => {
    expect(at('bus/iron').x + (laneLengths(layout, SIZE.width).get('bus/iron') ?? 0)).toBeGreaterThan(at('science').x + SIZE.width);
  });

  it('arranges two factories below each other, each along its own bus', () => {
    const copy = sample();
    const prefix = (id: string) => `part-1/${id}`;
    const both = {
      nodes: [...sample().nodes, ...copy.nodes.map((entry) => ({ ...entry, id: prefix(entry.id) }))],
      edges: [...sample().edges, ...copy.edges.map((edge) => ({ ...edge, id: prefix(edge.id), source: prefix(edge.source), target: prefix(edge.target) }))],
    };
    const arranged = autoLayout(both, () => SIZE);
    const [first, second] = [arranged.nodes.slice(0, copy.nodes.length), arranged.nodes.slice(copy.nodes.length)];
    expect(Math.min(...second.map(({ y }) => y))).toBeGreaterThan(Math.max(...first.map(({ y }) => y + SIZE.height)));
    expect(second.map(({ x }) => x)).toEqual(first.map(({ x }) => x));

    const moved = { ...arranged, nodes: arranged.nodes.map((entry) => (entry.id === prefix('science') ? { ...entry, x: 9000 } : entry)) };
    expect(laneLengths(moved, SIZE.width).get('bus/iron')).toBe(laneLengths(arranged, SIZE.width).get('bus/iron'));
  });

  it('gives different items next to one block separate tracks', () => {
    const tracks = branchTracks(layout);
    expect(tracks.get('bus/iron>science>iron')).not.toBe(tracks.get('bus/gear>science>gear'));
  });

  it('draws a branch from the lane to the connector', () => {
    const branch = { side: 'in' as const, blockX: 500, blockY: 300, laneY: 10, laneX: 0, track: 1 };
    expect(branchPath(branch)).toMatchObject({ x: 463, path: expect.stringMatching(/^M 463 10 .* H 500$/) });
    expect(branchPath({ ...branch, blockX: 10 })).toBeUndefined();
  });
});

describe('inserting a blueprint', () => {
  const fragment: FactoryLayout = connect(
    { nodes: [node('source', { type: 'SOURCE', itemId: 'iron', x: 100 }), node('pipes', { x: 400, y: 40 })], edges: [] },
    'source',
    'pipes',
    'iron',
  );

  it('keeps pieces apart and places them at the given point', () => {
    const once = insertFragment(sample(), fragment, { x: 1000, y: 200 }, { joinBus: false, sizeOf: () => SIZE });
    const twice = insertFragment(once.layout, fragment, { x: 0, y: 0 }, { joinBus: false, sizeOf: () => SIZE });
    expect(new Set(twice.layout.nodes.map(({ id }) => id)).size).toBe(10);
    expect(once.layout.nodes.find(({ id }) => id === once.ids[1])).toMatchObject({ x: 1300, y: 240 });
    expect(once.layout.edges.at(-1)).toMatchObject({ source: once.ids[0], target: once.ids[1] });
  });

  it('moves below whatever is in the way', () => {
    const { layout, ids } = insertFragment({ nodes: [node('wall', {})], edges: [] }, fragment, { x: 10, y: 10 }, { joinBus: false, sizeOf: () => SIZE });
    expect(layout.nodes.find(({ id }) => id === ids[0])).toMatchObject({ x: 20, y: 160 });
  });

  it('takes items from the bus instead of a new delivery', () => {
    const { layout, ids } = insertFragment(sample(), fragment, { x: 0, y: 0 }, { joinBus: true, sizeOf: () => SIZE });
    expect(ids).toHaveLength(1);
    expect(layout.edges.at(-1)).toMatchObject({ source: 'bus/iron', target: ids[0], itemId: 'iron' });
  });
});

describe('turnBus', () => {
  const upright = emptyPlan('space-age');

  it('keeps laboratories at the end of the bus', () => {
    const turned = turnBus(upright, 'HORIZONTAL');
    expect(turned.logistics.busDirection).toBe('HORIZONTAL');
    expect(turned.laboratoryPlace).toEqual({ side: 'RIGHT' });
    expect(turnBus(turned, 'VERTICAL').laboratoryPlace).toEqual({ side: 'BOTTOM' });
  });

  it('leaves them where the player has put them', () => {
    expect(turnBus({ ...upright, laboratoryPlace: { side: 'TOP' } }, 'HORIZONTAL').laboratoryPlace).toEqual({ side: 'TOP' });
    expect(turnBus({ ...upright, laboratoryPlace: { x: 5, y: 7 } }, 'HORIZONTAL').laboratoryPlace).toEqual({ x: 5, y: 7 });
  });
});

describe('moveFurnaces', () => {
  const sideways = turnBus(emptyPlan('space-age'), 'HORIZONTAL');

  it('keeps laboratories at the end of a bus that begins at its furnaces', () => {
    const right = moveFurnaces(sideways, 'CENTRE_EAST', 'HORIZONTAL');
    expect(right).toMatchObject({ smelting: 'CENTRE_EAST', laboratoryPlace: { side: 'LEFT' } });
    expect(moveFurnaces(right, 'CENTRE_WEST', 'HORIZONTAL').laboratoryPlace).toEqual({ side: 'RIGHT' });
    expect(turnBus(right, 'VERTICAL')).toMatchObject({ smelting: 'CENTRE_EAST', laboratoryPlace: { side: 'BOTTOM' } });
  });

  it('turns a compact factory towards furnaces below it', () => {
    expect(moveFurnaces(emptyPlan('space-age'), 'CENTRE_SOUTH', undefined).laboratoryPlace).toEqual({ side: 'TOP' });
  });

  it('leaves the furnaces of an older project where they were on the map', () => {
    expect(turnBus({ ...sideways, smelting: 'CENTRE_LEFT' }, 'VERTICAL').smelting).toBe('CENTRE_SOUTH');
  });
});
