import type { CalculationResult, Step } from '../types/calculation';
import type { Machine } from '../types/gameData';
import type { MachineSetup, ProductionPlan } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { machineWorks, withEntry } from './plan';

export const SMELTING = 'smelting';
export const MINING = 'mining:basic-solid';

/** Machines of a recipe category that can stand on the planet of the plan. */
export function machinesOf(plan: ProductionPlan, index: GameIndex, category: string): Machine[] {
  return index.dataset.machines.filter((machine) => machine.categories.includes(category) && machineWorks(plan, index, machine));
}

/** The machine that recipes of the category get when they have none of their own. Follows the backend. */
export function chosenMachine(plan: ProductionPlan, index: GameIndex, category: string): Machine | undefined {
  const working = machinesOf(plan, index, category);
  const find = (id: string | undefined) => working.find((machine) => machine.id === id);
  return find(plan.machineChoices[category]) ?? find(index.dataset.defaults.machines[category]) ?? working[0];
}

/** Recipes of the category that have equipment of their own and so ignore the common one. */
export function recipesWithOwnSetup(plan: ProductionPlan, index: GameIndex, category: string): string[] {
  return Object.keys(plan.recipeSetups).filter((id) => index.recipes.get(id)?.categories.includes(category));
}

/** Gives every recipe of the category the same machine and equipment, those set up one by one included. */
export function equipAll(
  plan: ProductionPlan,
  index: GameIndex,
  category: string,
  machineId: string,
  setup: MachineSetup | undefined,
): ProductionPlan {
  const own = new Set(recipesWithOwnSetup(plan, index, category));
  return {
    ...plan,
    machineChoices: { ...plan.machineChoices, [category]: machineId },
    machineSetups: withEntry(plan.machineSetups, machineId, setup),
    recipeSetups: Object.fromEntries(Object.entries(plan.recipeSetups).filter(([id]) => !own.has(id))),
  };
}

const withoutModules = (setup: MachineSetup): MachineSetup => ({ ...setup, modules: [], beacons: [] });

/** The same plan with empty furnaces and drills, to show what the modules change. `undefined` when there are none. */
export function planWithoutModules(plan: ProductionPlan, index: GameIndex): ProductionPlan | undefined {
  const empty = (setups: Record<string, MachineSetup>, isOurs: (id: string) => boolean) =>
    Object.fromEntries(Object.entries(setups).map(([id, setup]) => [id, isOurs(id) ? withoutModules(setup) : setup]));
  const isOurs = (categories: string[] | undefined) => categories?.some((id) => id === SMELTING || id.startsWith('mining:')) ?? false;
  const ownMachine = (id: string) => isOurs(index.machines.get(id)?.categories);
  const ownRecipe = (id: string) => isOurs(index.recipes.get(id)?.categories);
  const hasModules = (setups: Record<string, MachineSetup>, isOurSetup: (id: string) => boolean) =>
    Object.entries(setups).some(([id, { modules, beacons }]) => isOurSetup(id) && (modules?.length ?? 0) + (beacons?.length ?? 0) > 0);
  if (!plan.modules && !hasModules(plan.machineSetups, ownMachine) && !hasModules(plan.recipeSetups, ownRecipe)) return undefined;
  return { ...plan, modules: undefined, machineSetups: empty(plan.machineSetups, ownMachine), recipeSetups: empty(plan.recipeSetups, ownRecipe) };
}

const sum = (steps: Step[], valueOf: (step: Step) => number) => steps.reduce((total, step) => total + valueOf(step), 0);

export interface MinedItem {
  itemId: string;
  perSecond: number;
  drills: number;
  drillsRequired: number;
}

export interface SmeltingSummary {
  furnaces: number;
  furnacesRequired: number;
  furnaceWatts: number;
  furnaceFuelWatts: number;
  drills: number;
  drillWatts: number;
  mined: MinedItem[];
  /** Any step in a furnace; all of them have the same equipment unless set up one by one. */
  example?: Step;
}

/** Furnaces, ore and drills picked out of a calculated factory. */
export function summarizeSmelting(result: CalculationResult, index: GameIndex): SmeltingSummary {
  const smelting = result.steps.filter(({ recipeId }) => index.recipes.get(recipeId)?.categories.includes(SMELTING));
  const mining = result.steps.filter(({ kind, outputs }) => kind === 'MINING' && outputs.every(({ itemId }) => !index.isFluid(itemId)));
  return {
    furnaces: sum(smelting, (step) => step.machinesBuilt),
    furnacesRequired: sum(smelting, (step) => step.machinesRequired),
    furnaceWatts: sum(smelting, ({ power }) => power.averageElectricWatts),
    furnaceFuelWatts: sum(smelting, ({ power }) => power.fuelWatts),
    drills: sum(mining, (step) => step.machinesBuilt),
    drillWatts: sum(mining, ({ power }) => power.averageElectricWatts),
    mined: mining.flatMap(({ outputs, machinesBuilt, machinesRequired }) =>
      outputs.slice(0, 1).map(({ itemId, perSecond }) => ({ itemId, perSecond, drills: machinesBuilt, drillsRequired: machinesRequired })),
    ),
    example: smelting[0],
  };
}
