import { describe, expect, it } from 'vitest';
import type { Recipe } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import { autoLayout } from './autoLayout';
import { GameIndex } from './gameIndex';
import { isLab, nextTiers, researchLast, technologiesFor, withResearch } from './research';
import { dataset } from './testData';

const RED = 'automation-science-pack';
const GREEN = 'logistic-science-pack';
const BLUE = 'chemical-science-pack';
const technology = (name: string, packs: string[], unlocks?: string[]): Recipe => ({
  id: `research:${name}`,
  name,
  kind: 'RESEARCH',
  categories: ['research'],
  seconds: 10,
  ingredients: packs.map((item) => ({ item, amount: 1 })),
  products: [{ item: `research:${name}`, amount: 1 }],
  research: { units: 75, unlocks },
});
const index = new GameIndex({
  ...dataset,
  recipes: [
    ...dataset.recipes,
    technology('automation', [RED]),
    technology('green', [RED], [GREEN]),
    technology('steel', [RED, GREEN]),
    technology('military', [RED, GREEN], ['military-science-pack']),
    technology('blue', [RED, GREEN], [BLUE]),
    technology('laser', [RED, GREEN, BLUE]),
  ],
});
const names = (...packs: string[]) => technologiesFor(index, new Set(packs)).map(({ name }) => name);

describe('technologies for the chosen packs', () => {
  it('start with the one that opens the next pack', () => {
    expect(names(RED)).toEqual(['green', 'automation']);
    expect(names(RED, GREEN)).toEqual(['blue', 'military', 'steel', 'automation', 'green']);
  });

  it('put those that use most packs first when nothing new can be opened', () => {
    expect(names(RED, GREEN, BLUE, 'military-science-pack')[0]).toBe('laser');
  });

  it('suggest only those that lead to a missing pack', () => {
    const packs = new Set([RED, GREEN]);
    expect(nextTiers(technologiesFor(index, packs), packs).map(({ name }) => name)).toEqual(['blue', 'military']);
  });

  it('never need a pack that the factory does not make', () => {
    expect(names(GREEN)).toEqual([]);
  });
});

it('replaces the packs of the technology with the research', () => {
  const packs = [RED, GREEN, 'military-science-pack'].map((itemId) => ({ itemId, amount: 45, unit: 'PER_MINUTE' as const }));
  expect(withResearch(packs, undefined, 45)).toBe(packs);
  expect(withResearch(packs, technology('blue', [RED, GREEN]), 45)).toEqual([
    { itemId: 'research:blue', amount: 45, unit: 'PER_MINUTE' },
    { itemId: 'military-science-pack', amount: 45, unit: 'PER_MINUTE' },
  ]);
});

it('lists technologies after products', () => {
  const item = (id: string, type: 'ITEM' | 'RESEARCH') => ({ id, name: id, type, group: '' });
  expect(researchLast([item('t', 'RESEARCH'), item('a', 'ITEM'), item('b', 'ITEM')]).map(({ id }) => id)).toEqual(['a', 'b', 't']);
});

it('puts laboratories behind the blocks of all packs', () => {
  const machines = (id: string) => ({ id, type: 'MACHINES' as const, recipeId: id, x: 0, y: 0 });
  const edge = (source: string, target: string, itemId: string) => ({ id: `${source}>${target}`, source, target, itemId, lines: 1 });
  const layout: FactoryLayout = {
    nodes: [{ id: 'bus', type: 'BUS', itemId: 'iron', x: 0, y: 0 }, machines('research:blue'), machines('smelter'), machines('red'), machines('green')],
    edges: [
      edge('smelter', 'bus', 'iron'),
      edge('bus', 'red', 'iron'),
      edge('bus', 'green', 'iron'),
      edge('red', 'research:blue', RED),
      edge('green', 'research:blue', GREEN),
    ],
  };
  const { nodes } = autoLayout(layout, () => ({ width: 250, height: 100 }));
  const labs = nodes.find(isLab);
  expect(labs?.id).toBe('research:blue');
  for (const node of nodes) if (node.id === 'red' || node.id === 'green') expect(node.x + 250).toBeLessThan(labs?.x ?? 0);
});
