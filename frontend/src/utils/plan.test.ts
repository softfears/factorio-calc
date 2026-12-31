import { describe, expect, it } from 'vitest';
import { fromSlots, modulesForMachine, toSlots } from './equipment';
import { activeRecipe, chooseRecipe, compactSetup, emptyPlan, hasGoals, importItem, planOnPlanet, usesKovarex, withEntry } from './plan';
import { GameIndex } from './gameIndex';
import { dataset, index } from './testData';

const plan = emptyPlan('test');

describe('recipe choice', () => {
  it('falls back to the default recipe and respects deliveries from outside', () => {
    expect(activeRecipe(plan, index, 'iron-plate')).toBe('iron-plate');
    const imported = { ...plan, ...importItem(plan, 'iron-plate') };
    expect(activeRecipe(imported, index, 'iron-plate')).toBeUndefined();
    const restored = { ...imported, ...chooseRecipe(imported, index, 'iron-plate', 'iron-plate') };
    expect(activeRecipe(restored, index, 'iron-plate')).toBe('iron-plate');
    expect(restored.recipeChoices).toEqual({});
  });

  it('follows the planet of the factory', () => {
    const there = { ...plan, planetId: 'vulcanus' };
    expect(activeRecipe(there, index, 'iron-plate')).toBe('casting-iron');
    expect(activeRecipe({ ...plan, planetId: 'nauvis' }, index, 'iron-plate')).toBe('iron-plate');
    expect(chooseRecipe(there, index, 'iron-plate', 'casting-iron').recipeChoices).toEqual({});
    expect(chooseRecipe(there, index, 'iron-plate', 'iron-plate').recipeChoices).toEqual({ 'iron-plate': 'iron-plate' });
  });

  it('takes the recipes of the power plant from its source', () => {
    const power = { sourceId: 'steam', coverFactory: true, extraMegawatts: 0, groupedReactors: true };
    expect(activeRecipe(plan, index, 'electricity')).toBeUndefined();
    expect(activeRecipe({ ...plan, power }, index, 'electricity')).toBe('generate:steam-engine');
  });

  it('uses Kovarex by default for a supported nuclear power plant', () => {
    const power = { sourceId: 'nuclear', coverFactory: true, extraMegawatts: 0, groupedReactors: true };
    expect(activeRecipe({ ...plan, power: { ...power, kovarexEnrichment: true } }, index, 'uranium-235')).toBe('kovarex-enrichment-process');
    expect(activeRecipe({ ...plan, power }, index, 'uranium-235')).toBe('kovarex-enrichment-process');
    expect(activeRecipe({ ...plan, power: { ...power, kovarexEnrichment: false } }, index, 'uranium-235')).not.toBe('kovarex-enrichment-process');
    expect(usesKovarex({ ...plan, power: { ...power, sourceId: 'steam' } }, index)).toBe(false);
    expect(usesKovarex({ ...plan, power, importedItems: ['uranium-fuel-cell'] }, index)).toBe(false);
    expect(usesKovarex({ ...plan, power }, new GameIndex({ ...dataset, gameVersion: '1.1.110' }))).toBe(false);
  });

  it('starts a factory on another planet with the same equipment and no goals', () => {
    const plan2 = { ...plan, targets: [{ itemId: 'coal', amount: 1, unit: 'PER_SECOND' as const }], machineChoices: { smelting: 'electric-furnace' } };
    const other = planOnPlanet(plan2, 'vulcanus');
    expect(other).toMatchObject({ planetId: 'vulcanus', targets: [], machineChoices: { smelting: 'electric-furnace' } });
    expect(hasGoals(other)).toBe(false);
  });
});

describe('settings maps', () => {
  it('removes an entry to bring back the default', () => {
    expect(withEntry({ a: 1, b: 2 }, 'a', undefined)).toEqual({ b: 2 });
    expect(withEntry({ a: 1 }, 'b', 2)).toEqual({ a: 1, b: 2 });
  });

  it('keeps an empty module list, which means "no modules"', () => {
    expect(compactSetup({ modules: undefined })).toBeUndefined();
    expect(compactSetup({ modules: [] })).toEqual({ modules: [] });
  });
});

describe('modules', () => {
  it('converts between slots and counted selections', () => {
    const selections = [{ moduleId: 'speed-module', count: 2 }, { moduleId: 'speed-module', qualityId: 'rare', count: 1 }];
    expect(toSlots(selections)).toHaveLength(3);
    expect(fromSlots(toSlots(selections))).toEqual(selections);
  });

  it('offers productivity only when both machine and recipe accept it', () => {
    const furnace = index.machines.get('electric-furnace');
    const recipe = index.recipes.get('iron-plate');
    if (!furnace || !recipe) throw new Error('missing test data');
    expect(modulesForMachine(dataset.modules, furnace)).toHaveLength(2);
    expect(modulesForMachine(dataset.modules, furnace, recipe).map(({ id }) => id)).toEqual(['speed-module']);
  });
});
