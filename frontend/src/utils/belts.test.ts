import { expect, it } from 'vitest';
import type { FactoryLayout } from '../types/layout';
import { drawnBeltIds, keepBelts } from './belts';
import { emptyPlan } from './plan';
import { index } from './testData';

const plan = emptyPlan('test');
const faster = { ...plan, logistics: { beltId: 'fast-transport-belt' } };
const layout: FactoryLayout = {
  nodes: [
    { id: 'ore', type: 'SOURCE', itemId: 'iron-ore', x: 0, y: 0 },
    { id: 'bus', type: 'BUS', itemId: 'iron-ore', lines: 2, x: 0, y: 0 },
  ],
  edges: [
    { id: 'a', source: 'ore', target: 'bus', itemId: 'iron-ore', lines: 1 },
    { id: 'b', source: 'ore', target: 'bus', itemId: 'iron-ore', beltId: 'fast-transport-belt', lines: 1 },
  ],
};

it('finds every belt tier of the drawing', () => {
  expect([...drawnBeltIds(layout, plan, index)].sort()).toEqual(['fast-transport-belt', 'transport-belt']);
  expect([...drawnBeltIds(layout, faster, index)]).toEqual(['fast-transport-belt']);
});

it('keeps the belts of the drawing when the plan gets faster ones', () => {
  const kept = keepBelts(layout, plan, faster, index);
  expect(kept.nodes.map(({ beltId }) => beltId)).toEqual([undefined, 'transport-belt']);
  expect(kept.edges.map(({ beltId }) => beltId)).toEqual(['transport-belt', 'fast-transport-belt']);
  expect(keepBelts(layout, plan, plan, index)).toBe(layout);
});
