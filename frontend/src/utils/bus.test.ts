import { describe, expect, it } from 'vitest';
import type { FactoryLayout, LayoutNode } from '../types/layout';
import { autoLayout } from './autoLayout';
import { branchPath, branchTracks, laneHeight, laneLengths, styleOf } from './bus';
import { connect, insertFragment } from './layoutEdit';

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

  it('is exported with a main bus only when the drawing has one', () => {
    expect(styleOf(layout)).toBe('MAIN_BUS');
    expect(styleOf({ nodes: [node('gears', {})], edges: [] })).toBe('COMPACT');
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
