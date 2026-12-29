import { describe, expect, it } from 'vitest';
import type { Beacon, Machine, Recipe } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import { autoLayout } from './autoLayout';
import { GameIndex } from './gameIndex';
import { isLab, researchCycles, researchLast, usualCycle, withBeaconModules, withLaboratories, withLaboratoriesOf, withLaboratoryScheme } from './research';
import { emptyPlan } from './plan';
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

  it('are planned for the usual 30 s, not for the slowest technologies', () => {
    const cycle = (seconds: number, technologies: number) => ({ seconds, technologies });
    // Automation, logistic, chemical and production packs in Space Age, then the same with military and utility ones.
    expect(usualCycle([cycle(60, 106), cycle(45, 99), cycle(35, 96), cycle(30, 95)])).toBe(30);
    expect(usualCycle([cycle(60, 166), cycle(45, 132), cycle(35, 126), cycle(30, 125)])).toBe(30);
    expect(usualCycle(cycles(GREEN))).toBe(30);
    expect(usualCycle([cycle(60, 3)])).toBe(60);
  });

  it('can stand for packs that no technology uses on their own', () => {
    expect(cycles(GREEN)).toEqual([{ seconds: 30, technologies: 0 }]);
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

describe('arrangement of the laboratories', () => {
  const beacon: Beacon = { id: 'beacon', name: 'Beacon', moduleSlots: 2, effectivity: 1.5, powerWatts: 480_000, allowedEffects: ['speed'] };
  const lab: Machine = { id: 'lab', name: 'Lab', kind: 'LABORATORY', speed: 1, categories: ['research'], energy: { type: 'ELECTRIC' }, size: [3, 3] };
  const game = new GameIndex({ ...dataset, machines: [...dataset.machines, lab], beacons: [beacon] });
  const modules = [{ moduleId: 'speed-module', count: 2 }];

  it('keeps the modules of its beacons with the laboratory', () => {
    const plan = withBeaconModules(withLaboratoryScheme(emptyPlan(dataset.id), game, 'BEACON_ROWS'), game, modules);
    expect(plan.laboratoryScheme).toBe('BEACON_ROWS');
    expect(plan.machineSetups.lab?.beacons).toEqual([{ beaconId: beacon.id, count: 1, modules }]);
    expect(withLaboratoryScheme(plan, game, 'BEACON_RING').machineSetups).toEqual(plan.machineSetups);
  });

  it('changes the number of laboratories and nothing else in the drawing', () => {
    const node = (id: string, recipeId: string, machineCount: number) => ({ id, type: 'MACHINES' as const, recipeId, machineCount, x: 0, y: 0 });
    const drawn = { nodes: [node('a', 'iron-plate', 5), node('b', 'laboratories:60:automation', 60)], edges: [] };
    const balanced = { nodes: [node('a', 'iron-plate', 1), node('b', 'laboratories:60:automation', 12)], edges: [] };
    expect(withLaboratoriesOf(drawn, balanced).nodes.map(({ machineCount }) => machineCount)).toEqual([5, 12]);
  });

  it('forgets beacons that will not be built, and nothing else', () => {
    const own = { ...emptyPlan(dataset.id), machineSetups: { lab: { modules } } };
    const plan = withLaboratoryScheme(withBeaconModules(own, game, modules), game, 'PAIRS');
    expect(plan.machineSetups).toEqual(own.machineSetups);
  });
});
