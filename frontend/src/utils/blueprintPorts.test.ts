import { expect, it } from 'vitest';
import type { BlueprintPort } from '../types/blueprint';
import { groupPorts } from './blueprintPorts';

const port = (itemId: string, x: number, isInput = true): BlueprintPort => ({
  itemId,
  isInput,
  perSecond: 2,
  x,
  y: 0,
  edge: isInput ? 'NORTH' : 'SOUTH',
});

it('joins neighbouring belts with the same item in the order of the blueprint', () => {
  const ports = [port('iron-ore', 4), port('coal', 0), port('iron-ore', 2), port('coal', 6), port('gear', 1, false)];

  expect(groupPorts(ports, true)).toEqual([
    { itemId: 'coal', perSecond: 2, count: 1, edge: 'NORTH' },
    { itemId: 'iron-ore', perSecond: 4, count: 2, edge: 'NORTH' },
    { itemId: 'coal', perSecond: 2, count: 1, edge: 'NORTH' },
  ]);
  expect(groupPorts(ports, false)).toEqual([{ itemId: 'gear', perSecond: 2, count: 1, edge: 'SOUTH' }]);
});
