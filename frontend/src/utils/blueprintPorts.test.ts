import { expect, it } from 'vitest';
import { groupPorts } from './blueprintPorts';

const port = (itemId: string, x: number, isInput = true) => ({ itemId, isInput, perSecond: 2, x, y: 0 });

it('joins neighbouring belts with the same item in the order of the blueprint', () => {
  const ports = [port('iron-ore', 4), port('coal', 0), port('iron-ore', 2), port('coal', 6), port('gear', 1, false)];

  expect(groupPorts(ports, true)).toEqual([
    { itemId: 'coal', perSecond: 2, count: 1 },
    { itemId: 'iron-ore', perSecond: 4, count: 2 },
    { itemId: 'coal', perSecond: 2, count: 1 },
  ]);
  expect(groupPorts(ports, false)).toEqual([{ itemId: 'gear', perSecond: 2, count: 1 }]);
});
