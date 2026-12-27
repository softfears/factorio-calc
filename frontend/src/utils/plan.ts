import type { GameDataset } from '../types/gameData';
import type { MachineSetup, ProductionPlan } from '../types/plan';

export function emptyPlan(datasetId: string): ProductionPlan {
  return {
    datasetId,
    targets: [],
    recipeChoices: {},
    importedItems: [],
    machineChoices: {},
    machineSetups: {},
    recipeSetups: {},
    fuelChoices: {},
    includeFuel: true,
    researchLevels: {},
    resourceYieldPercent: 100,
    logistics: {},
  };
}

/** A copy of the map with one entry changed; `undefined` removes it, which brings the default back. */
export function withEntry<T>(map: Record<string, T>, key: string, value: T | undefined): Record<string, T> {
  if (value !== undefined) return { ...map, [key]: value };
  return Object.fromEntries(Object.entries(map).filter(([existing]) => existing !== key));
}

/** Drops unset fields; `undefined` when nothing is left, so that defaults apply again. */
export function compactSetup(setup: MachineSetup): MachineSetup | undefined {
  const entries = Object.entries(setup).filter(([, value]) => value !== undefined);
  return entries.length === 0 ? undefined : (Object.fromEntries(entries) as MachineSetup);
}

/** The recipe that makes an item in this plan; `undefined` means the item comes from outside. */
export function activeRecipe(plan: ProductionPlan, dataset: GameDataset, itemId: string): string | undefined {
  if (plan.importedItems.includes(itemId)) return undefined;
  return plan.recipeChoices[itemId] ?? dataset.defaults.recipes[itemId];
}

/** Makes the item inside the factory with the given recipe. */
export function chooseRecipe(
  plan: ProductionPlan,
  dataset: GameDataset,
  itemId: string,
  recipeId: string,
): Pick<ProductionPlan, 'recipeChoices' | 'importedItems'> {
  const isDefault = dataset.defaults.recipes[itemId] === recipeId;
  return {
    recipeChoices: withEntry(plan.recipeChoices, itemId, isDefault ? undefined : recipeId),
    importedItems: plan.importedItems.filter((id) => id !== itemId),
  };
}

/** Takes the item from outside instead of making it. */
export function importItem(plan: ProductionPlan, itemId: string): Pick<ProductionPlan, 'importedItems'> {
  return { importedItems: [...plan.importedItems.filter((id) => id !== itemId), itemId] };
}
