import { describe, expect, it } from 'vitest';
import type { Recipe } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import { autoLayout } from './autoLayout';
import { GameIndex } from './gameIndex';
import { isLab, researchCycles, researchLast, withLaboratories } from './research';
import { dataset } from './testData';

const RED = 'automation-science-pack';
const GREEN = 'logistic-science-pack';
const BLUE = 'chemical-science-pack';
const technology = (name: string, packs: string[], seconds = 10): Recipe => ({
  id: `research:${name}`,
  name,
  kind: 'RESEARCH',
  categories: ['research'],
  seconds,
  ingredients: packs.map((item) => ({ item, amount: 1 })),
  products: [{ item: `research:${name}`, amount: 1 }],
  research: { units: 75 },
});
const index = new GameIndex({
  ...dataset,
  recipes: [
    ...dataset.recipes,
    technology('automation', [RED]),
    technology('green', [RED]),
    technology('steel', [RED, GREEN]),
    technology('blue', [RED, GREEN], 60),
    technology('laser', [RED, GREEN, BLUE]),
  ],
});
const cycles = (...packs: string[]) => researchCycles(index, new Set(packs));

describe('laboratories without a technology', () => {
  it('keep up with the slowest technology of the chosen packs', () => {
    expect(cycles(RED)).toEqual([{ seconds: 10, technologies: 2 }]);
    expect(cycles(RED, GREEN)).toEqual([
      { seconds: 60, technologies: 4 },
      { seconds: 10, technologies: 3 },
    ]);
  });

  it('can stand for packs that no technology uses on their own', () => {
    expect(cycles(GREEN)).toEqual([{ seconds: 60, technologies: 0 }]);
  });

  it('take all packs as one goal that the index knows', () => {
    const [target] = withLaboratories([RED, GREEN], 60, 45);
    expect(target).toEqual({ itemId: 'laboratories:60:automation+logistic', amount: 45, unit: 'PER_MINUTE' });
    const id = target?.itemId ?? '';
    expect(index.recipes.get(id)).toMatchObject({ seconds: 60, ingredients: [{ item: RED }, { item: GREEN }] });
    expect(index.recipeName(id)).toBe('Laboratoria');
    expect(index.isResearch(id)).toBe(true);
    expect(index.recipesProducing(id)).toHaveLength(1);
    expect(isLab({ type: 'MACHINES', recipeId: id })).toBe(true);
    expect(withLaboratories([], 60, 45)).toEqual([]);
  });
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
