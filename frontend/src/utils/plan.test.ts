import { describe, expect, it } from 'vitest';
import { fromSlots, modulesForMachine, toSlots } from './equipment';
import { activeRecipe, chooseRecipe, compactSetup, emptyPlan, importItem, withEntry } from './plan';
import { dataset, index } from './testData';

const plan = emptyPlan('test');

describe('recipe choice', () => {
  it('falls back to the default recipe and respects deliveries from outside', () => {
    expect(activeRecipe(plan, dataset, 'iron-plate')).toBe('iron-plate');
    const imported = { ...plan, ...importItem(plan, 'iron-plate') };
    expect(activeRecipe(imported, dataset, 'iron-plate')).toBeUndefined();
    const restored = { ...imported, ...chooseRecipe(imported, dataset, 'iron-plate', 'iron-plate') };
    expect(activeRecipe(restored, dataset, 'iron-plate')).toBe('iron-plate');
    expect(restored.recipeChoices).toEqual({});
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
