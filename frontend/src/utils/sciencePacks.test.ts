import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import type { GameDataset } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import { GameIndex } from './gameIndex';
import { emptyPlan } from './plan';
import { sciencePacksFor, targetsCovering } from './sciencePacks';

/** The real data, because what can be made where follows from it alone. The API fills in empty lists. */
function real(id: string): GameIndex {
  const file = readFileSync(`../backend/src/main/resources/datasets/${id}/dataset.json`, 'utf8');
  const dataset = JSON.parse(file) as GameDataset;
  const recipes = dataset.recipes.map((recipe) => ({ ...recipe, ingredients: recipe.ingredients ?? [], products: recipe.products ?? [] }));
  return new GameIndex({ ...dataset, recipes });
}

describe('science packs', () => {
  const index = real('space-age-2.1');
  const names = (planetId: string | undefined, of = index) => sciencePacksFor({ ...emptyPlan('test'), planetId }, of).map(({ name }) => name);
  const FIRST_SIX = ['Czerwony', 'Zielony', 'Wojskowy', 'Niebieski', 'Fioletowy', 'Żółty'];

  it('offers every pack of a planet from the lowest tier to the highest', () => {
    expect(names('nauvis')).toEqual(FIRST_SIX);
    expect(names('vulcanus')).toEqual([...FIRST_SIX, 'Metalurgiczny']);
    expect(names('fulgora')).toEqual([...FIRST_SIX.filter((name) => name !== 'Wojskowy'), 'Elektromagnetyczny']);
    expect(names('gleba')).toEqual([...FIRST_SIX, 'Rolniczy']);
    expect(names('aquilo')).toEqual(['Kriogeniczny']);
    expect(names('shattered-planet')).toEqual(['Czerwony', 'Zielony', 'Kosmiczny', 'Prometowy']);
    expect(names(undefined)).toHaveLength(12);
  });

  it('counts the pack of a rocket launch in games without platforms', () => {
    for (const id of ['vanilla-2.1', 'vanilla-1.1']) expect(names(undefined, real(id))).toEqual([...FIRST_SIX, 'Kosmiczny']);
  });
});

describe('targets after adding a factory', () => {
  const outlet = (id: string, itemId: string, ratePerSecond?: number) => ({ id, type: 'SINK' as const, itemId, ratePerSecond, x: 0, y: 0 });
  const layout: FactoryLayout = { nodes: [outlet('a', 'red', 1), outlet('b', 'red', 0.5), outlet('c', 'blue', 1), outlet('d', 'red')], edges: [] };

  const made = (...ids: string[]) => ids.map((itemId) => ({ itemId, amount: 1, unit: 'PER_MINUTE' as const }));

  it('add up what all factories deliver and leave other targets alone', () => {
    const targets = [
      { itemId: 'red', amount: 60, unit: 'PER_MINUTE' as const },
      { itemId: 'plate', amount: 5, unit: 'PER_SECOND' as const },
    ];
    expect(targetsCovering(targets, layout, made('red', 'blue'))).toEqual([
      { itemId: 'red', amount: 90, unit: 'PER_MINUTE' },
      { itemId: 'plate', amount: 5, unit: 'PER_SECOND' },
      { itemId: 'blue', amount: 60, unit: 'PER_MINUTE' },
    ]);
  });

  it('remember how much of a part to keep in chests', () => {
    const added = [{ itemId: 'red', amount: 90, unit: 'PER_MINUTE' as const, stock: 200 }];
    expect(targetsCovering([], layout, added)).toEqual([{ itemId: 'red', amount: 90, unit: 'PER_MINUTE', stock: 200 }]);
    expect(targetsCovering(added, layout, [{ itemId: 'red', amount: 90, unit: 'PER_MINUTE', stock: 100 }])).toEqual(added);
  });

  it('never lower a target set in the calculator', () => {
    const targets = [{ itemId: 'red', amount: 300, unit: 'PER_MINUTE' as const }];
    expect(targetsCovering(targets, layout, made('red'))).toEqual(targets);
  });
});
