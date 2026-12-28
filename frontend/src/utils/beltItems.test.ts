import { describe, expect, it } from 'vitest';
import type { DrawnEntity } from '../types/blueprint';
import { beltItems } from './beltItems';

const entity = (name: string, x: number, y: number, turns: number, size: [number, number] = [1, 1], groupId?: string): DrawnEntity => ({
  name,
  x,
  y,
  width: size[0],
  height: size[1],
  turns,
  groupId,
});
const input = (itemId: string, x: number) => ({ itemId, isInput: true, perSecond: 1, x, y: 0, edge: 'NORTH' as const });

describe('items on belts', () => {
  it('follow splitters and tunnels, but not the belt that a tunnel crosses', () => {
    const splitter = entity('splitter', 0, 1, 2, [2, 1]);
    const entrance = entity('underground-belt', 1, 2, 1);
    const crossed = entity('transport-belt', 2, 2, 2);
    const exit = entity('underground-belt', 3, 2, 1);
    const end = entity('transport-belt', 4, 2, 2);
    const drawing = [entity('transport-belt', 0, 0, 2), entity('transport-belt', 2, 0, 2), entity('transport-belt', 2, 1, 2), splitter, entrance, crossed, exit, end];
    const items = beltItems(drawing, [input('iron', 0), input('copper', 2)], () => []);
    expect([splitter, entrance, crossed, exit, end].map((belt) => items.get(belt))).toEqual([['iron'], ['iron'], ['copper'], ['iron'], ['iron']]);
  });

  it('start where an inserter empties a machine', () => {
    const machine = entity('assembling-machine-2', 0, 0, 0, [3, 3], 'gears');
    const filled = entity('transport-belt', 1, 4, 1);
    const emptied = entity('transport-belt', 1, -2, 1);
    const items = beltItems(
      [machine, entity('inserter', 1, 3, 0), entity('inserter', 1, -1, 0), filled, emptied],
      [],
      (groupId) => (groupId === 'gears' ? ['gear'] : []),
    );
    expect([...items]).toEqual([[filled, ['gear']]]);
  });

  it('change in a furnace whose recipe depends on what it gets', () => {
    const furnace = entity('stone-furnace', 0, 2, 0, [2, 2], 'furnaces');
    const ore = entity('transport-belt', 0, 0, 1);
    const plates = entity('transport-belt', 0, 5, 1);
    const items = beltItems([furnace, entity('inserter', 0, 1, 0), entity('inserter', 0, 4, 0), ore, plates], [input('ore', 0)], (_, received) =>
      received === 'ore' ? ['plate'] : [],
    );
    expect(items.get(plates)).toEqual(['plate']);
  });
});
