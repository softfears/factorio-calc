import { describe, expect, it } from 'vitest';
import type { FactoryLayout } from '../types/layout';
import { separateFactories } from './separateFactories';

const node = (id: string) => ({ id, type: 'MACHINES' as const, x: 0, y: 0 });
const layout: FactoryLayout = {
  nodes: ['a', 'furnace', 'b', 'c', 'd', 'e'].map(node),
  edges: [
    { id: '1', source: 'furnace', target: 'a', itemId: 'iron-plate', lines: 1 },
    { id: '2', source: 'c', target: 'b', itemId: 'pipe', lines: 1 },
  ],
  groups: [
    { id: 'group/smelting', name: 'Przepalanie', nodeIds: ['furnace'] },
    { id: 'g1', name: 'Pakiety', nodeIds: ['a'] },
    { id: 'g2', name: 'Części', nodeIds: ['b', 'd'] },
  ],
};

describe('separate factories', () => {
  it('keeps together what a connection or a frame joins', () => {
    expect(separateFactories(layout).map(({ name, nodeIds }) => [name, [...nodeIds]])).toEqual([
      ['Pakiety', ['a', 'furnace']],
      ['Części', ['b', 'c', 'd']],
      ['Fabryka 3', ['e']],
    ]);
  });
});
