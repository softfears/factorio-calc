import { describe, expect, it } from 'vitest';
import type { FactoryLayout, LayoutNode } from '../types/layout';
import { autoLayout } from './autoLayout';
import { groupBox } from './groups';
import { insertFragment } from './layoutEdit';
import { centreSide, normalSmelting, hiddenSmelting, removeShown, separateSmelting, shownLayout, shownUsers, runsBackwards } from './smeltingGroup';

const size = { width: 200, height: 100 };
const machines = (id: string): LayoutNode => ({ id, type: 'MACHINES', recipeId: id, machineCount: 1, x: 0, y: 0 });
const edge = (source: string, target: string, itemId: string) => ({ id: `${source}>${target}`, source, target, itemId, lines: 1 });

const chain: FactoryLayout = {
  nodes: ['ore', 'furnace', 'well', 'gears'].map(machines),
  edges: [edge('ore', 'furnace', 'iron-ore'), edge('furnace', 'gears', 'iron-plate'), edge('well', 'gears', 'water')],
  groups: [{ id: 'group/smelting', name: 'Przepalanie', nodeIds: ['ore', 'furnace'] }],
};
const bus: FactoryLayout = {
  ...chain,
  nodes: [...chain.nodes, ...['plates', 'wet'].map((id): LayoutNode => ({ id, type: 'BUS', itemId: id, lines: 1, x: 0, y: 0 }))],
  edges: [
    edge('ore', 'furnace', 'iron-ore'),
    edge('furnace', 'plates', 'iron-plate'),
    edge('plates', 'gears', 'iron-plate'),
    edge('well', 'wet', 'water'),
    edge('wet', 'gears', 'water'),
  ],
};

/** Molten metal goes to its user directly, beside the bus. */
const shortcut: FactoryLayout = { ...bus, edges: [...bus.edges, edge('furnace', 'gears', 'molten-iron')] };

describe('separate smelting', () => {
  it.each([
    ['chain', chain],
    ['main bus', bus],
    ['main bus with a direct connection', shortcut],
  ])('keeps other elements out of its frame: %s', (_, drawing) => {
    const { nodes, groups = [] } = autoLayout(drawing, () => size);
    const boxOf = (id: string) => nodes.filter((node) => node.id === id).map(({ x, y }) => ({ x, y, ...size }))[0];
    const frame = groups[0] && groupBox(groups[0], boxOf);
    expect(frame).toBeDefined();
    if (!frame) return;
    for (const { x, y } of nodes.filter(({ id }) => id !== 'ore' && id !== 'furnace')) {
      const isOutside = x >= frame.x + frame.width || x + size.width <= frame.x || y >= frame.y + frame.height || y + size.height <= frame.y;
      expect(isOutside).toBe(true);
    }
  });

  it('is still recognised in a factory added later', () => {
    const { layout } = insertFragment(chain, chain, { x: 0, y: 500 }, { joinBus: false, sizeOf: () => size });
    expect([...separateSmelting(layout)]).toEqual(['ore', 'furnace', 'part-1/ore', 'part-1/furnace']);
  });
});

describe('plan without separate furnaces', () => {
  const drilled: FactoryLayout = {
    ...bus,
    nodes: [...bus.nodes, machines('added-drill')],
    edges: [...bus.edges, edge('added-drill', 'furnace', 'iron-ore')],
  };
  const ids = ({ nodes }: FactoryLayout) => nodes.map(({ id }) => id);

  it('draws only the factory, starting with its plates', () => {
    const shown = shownLayout(drilled);
    expect(ids(shown)).toEqual(['well', 'gears', 'plates', 'wet']);
    expect(shown.edges.map(({ id }) => id)).toEqual(['plates>gears', 'well>wet', 'wet>gears']);
    expect(shown.groups).toEqual([]);
  });

  it('can bring the furnaces back', () => {
    expect(shownLayout(drilled, hiddenSmelting(drilled, true))).toBe(drilled);
  });

  it('leaves a factory with its own furnaces alone', () => {
    const together = { ...bus, groups: [] };
    expect(shownLayout(together)).toBe(together);
  });

  it('points at the drawn elements that hidden ones feed', () => {
    expect(shownUsers(drilled, 'added-drill')).toEqual(['plates']);
    expect(shownUsers(drilled, 'gears')).toEqual(['gears']);
  });

  it('removes furnaces with the last thing they feed', () => {
    expect(ids(removeShown(drilled, ['gears'], []))).toContain('furnace');
    expect(ids(removeShown(drilled, ['plates'], []))).toEqual(['well', 'gears', 'wet']);
    expect(removeShown(drilled, ids(shownLayout(drilled)), []).nodes).toEqual([]);
  });

  it('shows a centre that stands beside the factory, in a frame of its own', () => {
    const centre = { ...bus, groups: [{ id: 'group/smelting-centre', name: 'Centrum przepalania', nodeIds: ['ore', 'furnace'] }] };
    expect(shownLayout(centre)).toBe(centre);
    expect([...separateSmelting(centre)]).toEqual(['ore', 'furnace']);
  });
});

describe('centreSide', () => {
  it('moves old integrated furnaces beside the incoming end without reversing the factory or changing other choices', () => {
    expect(normalSmelting('INCLUDED', 'HORIZONTAL')).toBe('CENTRE_WEST');
    expect(normalSmelting('INCLUDED', 'VERTICAL')).toBe('CENTRE_NORTH');
    expect(normalSmelting(undefined, undefined)).toBe('CENTRE_NORTH');
    expect(normalSmelting('SEPARATE', 'HORIZONTAL')).toBe('SEPARATE');
    expect(normalSmelting('CENTRE_SOUTH', 'VERTICAL')).toBe('CENTRE_SOUTH');
  });

  it('reads the sides of older projects along the main bus', () => {
    expect(centreSide('CENTRE_LEFT', 'HORIZONTAL')).toBe('CENTRE_SOUTH');
    expect(centreSide('CENTRE_RIGHT', 'HORIZONTAL')).toBe('CENTRE_NORTH');
    expect(centreSide('CENTRE_LEFT')).toBe('CENTRE_WEST');
    expect(centreSide('CENTRE_WEST', 'HORIZONTAL')).toBe('CENTRE_WEST');
    expect(centreSide('SEPARATE')).toBeUndefined();
  });

  it('turns only a factory with its furnaces at the far end', () => {
    expect(runsBackwards('CENTRE_EAST', 'HORIZONTAL')).toBe(true);
    expect(runsBackwards('CENTRE_EAST', 'VERTICAL')).toBe(false);
    expect(runsBackwards('CENTRE_SOUTH')).toBe(true);
    expect(runsBackwards('CENTRE_SOUTH', 'HORIZONTAL')).toBe(false);
  });
});
