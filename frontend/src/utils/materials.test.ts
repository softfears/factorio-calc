import { describe, expect, it } from 'vitest';
import type { BlueprintContent } from '../types/blueprint';
import type { GameIndex } from './gameIndex';
import { missingParts, neededParts } from './materials';

const known = new Set(['transport-belt', 'assembling-machine-2', 'speed-module', 'stone-brick']);
const index = { items: known } as unknown as GameIndex;
const content: BlueprintContent = {
  index: 0,
  book: [],
  width: 1,
  height: 1,
  machines: [
    { id: 'a', machineId: 'assembling-machine-2', count: 3, setup: { modules: [{ moduleId: 'speed-module', count: 2 }] } },
    { id: 'b', machineId: 'assembling-machine-2', count: 1, setup: {} },
  ],
  others: [
    { name: 'transport-belt', count: 40 },
    { name: 'something-unknown', count: 5 },
  ],
  drawing: [],
  warnings: [],
};

describe('parts needed to build a blueprint', () => {
  const needed = neededParts({ content, copies: 2, flooring: { itemId: 'stone-brick', count: 10 } }, index);

  it('counts buildings, modules and flooring of every copy', () => {
    expect(needed).toEqual([
      { itemId: 'transport-belt', count: 80 },
      { itemId: 'stone-brick', count: 20 },
      { itemId: 'speed-module', count: 12 },
      { itemId: 'assembling-machine-2', count: 8 },
    ]);
  });

  it('takes away what the player has', () => {
    expect(missingParts(needed, { 'transport-belt': 100, 'stone-brick': 5 })).toEqual([
      { itemId: 'stone-brick', count: 15 },
      { itemId: 'speed-module', count: 12 },
      { itemId: 'assembling-machine-2', count: 8 },
    ]);
  });
});
