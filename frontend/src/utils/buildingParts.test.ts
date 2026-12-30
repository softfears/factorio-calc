import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import type { GameDataset } from '../types/gameData';
import type { FactoryLayout, LayoutNode } from '../types/layout';
import type { ProductionTarget } from '../types/plan';
import { chooseAssembler, drawnLineOf, inserterTiers, mostInChest, partGroupsFor, partsLinePlans, stockTargets, withPipedFluids } from './buildingParts';
import { GameIndex } from './gameIndex';
import { emptyPlan } from './plan';

function real(id: string): GameIndex {
  const dataset = JSON.parse(readFileSync(`../backend/src/main/resources/datasets/${id}/dataset.json`, 'utf8')) as GameDataset;
  const recipes = dataset.recipes.map((recipe) => ({ ...recipe, ingredients: recipe.ingredients ?? [], products: recipe.products ?? [] }));
  return new GameIndex({ ...dataset, recipes });
}

const index = real('space-age-2.1');
const partsOn = (planetId: string | undefined, of = index) => new Map(partGroupsFor({ ...emptyPlan('test'), planetId }, of).map(({ name, itemIds }) => [name, itemIds]));

describe('building parts', () => {
  it('offers every tier that can be made on the planet', () => {
    expect(partsOn('nauvis').get('Taśmy')).toEqual(['transport-belt', 'fast-transport-belt', 'express-transport-belt']);
    expect(partsOn('vulcanus').get('Splittery')).toEqual(['splitter', 'fast-splitter', 'express-splitter', 'turbo-splitter']);
    expect(partsOn('nauvis').get('Przejścia podziemne')).toEqual(['underground-belt', 'fast-underground-belt', 'express-underground-belt']);
    expect(partsOn('nauvis').get('Maszyny montażowe')).toEqual(['assembling-machine-1', 'assembling-machine-2', 'assembling-machine-3']);
    expect(partsOn('nauvis').get('Podajniki')).toContain('inserter');
    expect(partsOn('nauvis').get('Rury')).toEqual(['pipe', 'pipe-to-ground', 'pump']);
  });

  it('knows the parts of older versions', () => {
    expect(partsOn(undefined, real('vanilla-1.1')).get('Podajniki')).toContain('stack-filter-inserter');
  });

  it('names the tiers of inserters in every version', () => {
    expect(inserterTiers(index).map(({ id }) => id)).toEqual(['inserter', 'fast-inserter', 'bulk-inserter']);
    expect(inserterTiers(real('vanilla-1.1')).map(({ id }) => id)).toEqual(['inserter', 'fast-inserter', 'stack-inserter']);
  });

  it('spreads the stock over the time in which the chests fill', () => {
    const parts = new Map([['transport-belt', 200], ['splitter', undefined]]);
    expect(stockTargets(parts, 10)).toEqual([{ itemId: 'transport-belt', amount: 20, unit: 'PER_MINUTE', stock: 200 }]);
    expect(stockTargets(parts, undefined)).toEqual([]);
    expect(mostInChest('transport-belt', index)).toBe(3200);
  });

  it('plans a line that stands on its own beside a factory', () => {
    const power = { sourceId: 'steam', coverFactory: true, extraMegawatts: 0, groupedReactors: false };
    const line = partsLinePlans({ ...emptyPlan('test'), smelting: 'SEPARATE', power, targets: [{ itemId: 'automation-science-pack', amount: 60, unit: 'PER_MINUTE' }] }, new Map([['pipe', 100], ['splitter', undefined], ['pump', 50]]), { unit: 'PER_SECOND', amounts: new Map([['pipe', 2], ['splitter', 1]]) }, index);
    expect(line).toHaveLength(2);
    line.forEach((section) => expect(section).toMatchObject({ smelting: 'INCLUDED', power: undefined, importedItems: ['petroleum-gas', 'lubricant'] }));
    expect(line.map(({ targets }) => targets)).toEqual([
      [{ itemId: 'splitter', amount: 1, unit: 'PER_SECOND', stock: 1600, nonstop: true }],
      [{ itemId: 'pipe', amount: 2, unit: 'PER_SECOND', stock: 100, nonstop: true }],
    ]);
  });

  it.each(['space-age-2.1', 'vanilla-1.1'])('gives every kind of parts a section of its own in %s', (id) => {
    const game = real(id);
    const parts = partGroupsFor(emptyPlan('test'), game).flatMap(({ itemIds }) => itemIds);
    const amounts = new Map(parts.map((itemId) => [itemId, 5]));
    const sections = partsLinePlans(emptyPlan('test'), new Map(parts.map((itemId) => [itemId, undefined])), { unit: 'PER_MINUTE', amounts }, game).map(({ targets }) => targets.map(({ itemId }) => itemId));
    expect(sections.flat().toSorted()).toEqual(parts.toSorted());
    expect(sections).toContainEqual(['burner-inserter', 'inserter', 'long-handed-inserter'].filter((itemId) => parts.includes(itemId)));
    expect(sections.find((section) => section.includes('fast-inserter'))?.toSorted()).toEqual(['fast-inserter', 'filter-inserter'].filter((itemId) => parts.includes(itemId)));
    expect(sections.find((section) => section.includes('splitter'))).toEqual(expect.arrayContaining(['splitter', 'fast-splitter', 'express-splitter']));
  });

  it('smelts plates for the line even where the main factory gets them ready', () => {
    const plan = { ...emptyPlan('test'), planetId: 'nauvis', importedItems: ['iron-plate', 'electronic-circuit', 'water', 'tungsten-plate'] };
    const [line] = partsLinePlans(plan, new Map([['pipe', 100]]), { unit: 'PER_SECOND', amounts: new Map([['pipe', 2]]) }, index);
    expect(line?.importedItems).toEqual(['water', 'tungsten-plate', 'petroleum-gas', 'lubricant']);
  });

  it('keeps a drawn line apart when everything is drawn anew', () => {
    const sink = (id: string, itemId: string, ratePerSecond: number): LayoutNode => ({ id, type: 'SINK', itemId, ratePerSecond, x: 0, y: 0 });
    const layout: FactoryLayout = {
      nodes: [sink('a', 'automation-science-pack', 1), sink('b', 'pipe', 1), sink('c', 'pipe', 2), sink('d', 'splitter', 0.5)],
      edges: [],
      groups: [{ id: 'group/parts-line-1', name: 'Linia części', nodeIds: ['c', 'd'] }],
    };
    const packs: ProductionTarget = { itemId: 'automation-science-pack', amount: 60, unit: 'PER_MINUTE' };
    const line = drawnLineOf(layout, [packs, { itemId: 'pipe', amount: 180, unit: 'PER_MINUTE', stock: 100 }, { itemId: 'splitter', amount: 40, unit: 'PER_MINUTE', stock: 50 }], 'PER_MINUTE');
    expect(line?.others).toEqual([packs, { itemId: 'pipe', amount: 60, unit: 'PER_MINUTE' }]);
    expect(line?.parts).toEqual(new Map([['pipe', 100], ['splitter', 50]]));
    expect(line?.rates).toEqual({ unit: 'PER_MINUTE', amounts: new Map([['pipe', 120], ['splitter', 40]]) });
    expect(drawnLineOf({ ...layout, groups: [] }, [packs], 'PER_MINUTE')).toBeUndefined();
  });

  it('gives the chosen machine to the recipes that it can run', () => {
    const plan = { ...emptyPlan('test'), machineChoices: { smelting: 'steel-furnace' } };
    const best = chooseAssembler(plan, index, 'assembling-machine-3');
    expect(best.machineChoices).toMatchObject({ crafting: 'assembling-machine-3', 'crafting-with-fluid': 'assembling-machine-3', smelting: 'steel-furnace' });
    const first = chooseAssembler(best, index, 'assembling-machine-1').machineChoices;
    expect(first.crafting).toBe('assembling-machine-1');
    expect(first).not.toHaveProperty('crafting-with-fluid');
  });

  it('brings fluids made of oil through a pipe only when the factory fills chests', () => {
    const plan = { ...emptyPlan('test'), importedItems: ['lubricant', 'coal'] };
    expect(withPipedFluids({ ...plan, targets: stockTargets(new Map([['splitter', 50]]), 10) }).importedItems).toEqual(['lubricant', 'coal', 'petroleum-gas']);
    expect(withPipedFluids({ ...plan, targets: [{ itemId: 'splitter', amount: 5, unit: 'PER_MINUTE' }] }).importedItems).toEqual(['lubricant', 'coal']);
  });
});
