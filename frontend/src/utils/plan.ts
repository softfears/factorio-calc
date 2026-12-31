import type { Machine, Planet, Recipe } from '../types/gameData';
import type { MachineSetup, ProductionPlan } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { isLaboratoryWork } from './laboratoryWork';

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

/** New factories stand on the first planet. Games with a single planet do not mention it at all. */
export function startingPlanet(planets: Planet[]): string | undefined {
  return planets.length > 1 ? planets[0]?.id : undefined;
}

/** The same preferences for a new factory on another planet; what to make and how is decided there anew. */
export function planOnPlanet(plan: ProductionPlan, planetId: string | undefined): ProductionPlan {
  return {
    ...plan,
    planetId,
    targets: [],
    recipeChoices: {},
    importedItems: [],
    recipeSetups: {},
    fuelChoices: {},
    power: undefined,
  };
}

/** Whether the plan asks for anything: a product or a separate power plant. */
export function hasGoals({ targets, power }: ProductionPlan): boolean {
  return targets.length > 0 || (power?.extraMegawatts ?? 0) > 0;
}

/** Fuel burnt by machines of this plan unless a power plant has its own. */
export function usualFuel(plan: ProductionPlan, index: GameIndex, category: string): string | undefined {
  return plan.fuelChoices[category] ?? localFuel(plan, index, category);
}

/** Fuel suggested for the planet of the plan. */
export function localFuel({ planetId }: ProductionPlan, index: GameIndex, category: string): string | undefined {
  const planet = planetId === undefined ? undefined : index.planets.get(planetId);
  return planet?.fuels[category] ?? index.dataset.defaults.fuels[category];
}

const allowsSurface = (surfaces: string[] | undefined, planet: Planet) => !surfaces?.length || surfaces.includes(planet.surface);

export function machineWorks(plan: ProductionPlan, index: GameIndex, machine: Machine): boolean {
  const planet = plan.planetId === undefined ? undefined : index.planets.get(plan.planetId);
  return !planet || allowsSurface(machine.surfaces, planet);
}

/** Whether the planet of the plan allows the recipe and a machine for it. */
export function recipeWorks(plan: ProductionPlan, index: GameIndex, recipe: Recipe): boolean {
  const planet = plan.planetId === undefined ? undefined : index.planets.get(plan.planetId);
  if (!planet) return true;
  return (
    allowsSurface(recipe.surfaces, planet) &&
    (recipe.machineless === true || index.machinesFor(recipe).some((machine) => machineWorks(plan, index, machine)))
  );
}

/** Standard local fuel cycle for supported nuclear plants. Explicit legacy choices remain readable. */
export function usesKovarex(plan: ProductionPlan, index: GameIndex): boolean {
  const recipe = index.recipes.get('kovarex-enrichment-process');
  return plan.power?.sourceId === 'nuclear'
    && plan.power.kovarexEnrichment !== false
    && !index.dataset.gameVersion.startsWith('1.')
    && recipe !== undefined && recipeWorks(plan, index, recipe)
    && !plan.importedItems.some((id) => ['uranium-235', 'uranium-238', 'uranium-fuel-cell'].includes(id));
}

/** Recipe that follows from the chosen power source. */
export function powerRecipe(plan: ProductionPlan, index: GameIndex, itemId: string): string | undefined {
  const { power } = plan;
  if (itemId === 'uranium-235' && usesKovarex(plan, index)) return 'kovarex-enrichment-process';
  return power && index.powerSources.get(power.sourceId)?.recipes[itemId];
}

/** The recipe used when the user chooses nothing; `undefined` means a delivery from outside. */
function usualRecipe(plan: ProductionPlan, index: GameIndex, itemId: string): string | undefined {
  const byDefault = isLaboratoryWork(itemId) ? itemId : index.dataset.defaults.recipes[itemId];
  const planet = plan.planetId === undefined ? undefined : index.planets.get(plan.planetId);
  if (!planet) return byDefault;
  const isGoal = plan.targets.some((target) => target.itemId === itemId);
  if (planet.imports.includes(itemId) && !isGoal) return undefined;
  const local = index.recipes.get(planet.recipes[itemId] ?? byDefault ?? '');
  return local && recipeWorks(plan, index, local) ? local.id : undefined;
}

/** The recipe that makes an item in this plan; `undefined` means the item comes from outside. Follows the backend. */
export function activeRecipe(plan: ProductionPlan, index: GameIndex, itemId: string): string | undefined {
  const fixed = powerRecipe(plan, index, itemId);
  if (fixed !== undefined) return fixed;
  if (plan.importedItems.includes(itemId)) return undefined;
  return plan.recipeChoices[itemId] ?? usualRecipe(plan, index, itemId);
}

/** Makes the item inside the factory with the given recipe. */
export function chooseRecipe(
  plan: ProductionPlan,
  index: GameIndex,
  itemId: string,
  recipeId: string,
): Pick<ProductionPlan, 'recipeChoices' | 'importedItems'> {
  return {
    recipeChoices: withEntry(plan.recipeChoices, itemId, usualRecipe(plan, index, itemId) === recipeId ? undefined : recipeId),
    importedItems: plan.importedItems.filter((id) => id !== itemId),
  };
}

/** Takes the item from outside instead of making it. */
export function importItem(plan: ProductionPlan, itemId: string): Pick<ProductionPlan, 'importedItems'> {
  return { importedItems: [...plan.importedItems.filter((id) => id !== itemId), itemId] };
}
