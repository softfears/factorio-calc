import type { Inserter } from '../types/gameData';
import type { ProductionPlan, ProductionTarget, RateUnit } from '../types/plan';
import { beltTiers } from './belts';
import type { GameIndex } from './gameIndex';
import { recipeWorks } from './plan';

/** Parts that players build factories of, by kind. */
export interface PartGroup {
  name: string;
  itemIds: string[];
}

/** How many of each chosen part to keep in stock; `undefined` until the user says it. */
export type PartStock = ReadonlyMap<string, number | undefined>;

export const isAssembler = (machineId: string) => machineId.startsWith('assembling-machine-');

/** Parts that can be made where the factory stands, every kind from the lowest tier to the highest. */
export function partGroupsFor(plan: ProductionPlan, index: GameIndex): PartGroup[] {
  const { belts, inserters, machines, electricPoles } = index.dataset;
  const tiers = beltTiers(belts);
  const present = (ids: (string | undefined)[]) => ids.filter((id) => id !== undefined);
  const groups: PartGroup[] = [
    { name: 'Taśmy', itemIds: tiers.map(({ id }) => id) },
    { name: 'Przejścia podziemne', itemIds: present(tiers.map(({ undergroundId }) => undergroundId)) },
    { name: 'Splittery', itemIds: present(tiers.map(({ splitterId }) => splitterId)) },
    { name: 'Rury', itemIds: ['pipe', 'pipe-to-ground', 'pump'] },
    { name: 'Podajniki', itemIds: inserters.map(({ id }) => id) },
    { name: 'Maszyny montażowe', itemIds: machines.map(({ id }) => id).filter(isAssembler) },
    { name: 'Piece', itemIds: machines.filter(({ categories }) => categories.includes('smelting')).map(({ id }) => id) },
    { name: 'Słupy', itemIds: electricPoles.map(({ id }) => id) },
  ];
  const isMade = (itemId: string) => index.recipesProducing(itemId).some((recipe) => recipe.kind !== 'RECYCLING' && recipeWorks(plan, index, recipe));
  return groups.map((group) => ({ ...group, itemIds: group.itemIds.filter(isMade) })).filter(({ itemIds }) => itemIds.length > 0);
}

/** A chest fills in the given time and then stops its machines. */
export function stockTargets(parts: PartStock, minutes: number | undefined): ProductionTarget[] {
  if (minutes === undefined) return [];
  return [...parts].flatMap(([itemId, stock]) =>
    stock === undefined ? [] : [{ itemId, amount: Number((stock / minutes).toPrecision(10)), unit: 'PER_MINUTE' as const, stock }],
  );
}

/** How fast a line makes each chosen part, in one unit for all; `undefined` until the user says it. */
export interface PartRates {
  unit: RateUnit;
  amounts: ReadonlyMap<string, number | undefined>;
}

/** What the line has to make at least. A chest without a limit is one that fills up completely. */
function lineTargets(parts: PartStock, { unit, amounts }: PartRates, index: GameIndex): ProductionTarget[] {
  return [...parts].flatMap(([itemId, stock]) => {
    const amount = amounts.get(itemId);
    return amount === undefined ? [] : [{ itemId, amount, unit, stock: stock ?? mostInChest(itemId, index), nonstop: true }];
  });
}

/** A line beside another factory: furnaces of its own, power from outside, and machines that never wait for ingredients. */
export function partsLinePlan(plan: ProductionPlan, parts: PartStock, rates: PartRates, index: GameIndex): ProductionPlan {
  return withPipedFluids({ ...plan, targets: lineTargets(parts, rates, index), smelting: 'INCLUDED', power: undefined });
}

/** Every refinery stops once one of its products has nowhere to go, and with full chests that is always so. */
const PIPED_IN = ['petroleum-gas', 'lubricant'];

/** A factory that fills chests gets fluids made of oil through a pipe, because its own refineries would block each other. */
export function withPipedFluids(plan: ProductionPlan): ProductionPlan {
  if (!plan.targets.some(({ stock }) => stock !== undefined)) return plan;
  return { ...plan, importedItems: [...new Set([...plan.importedItems, ...PIPED_IN])] };
}

/** Slots of an iron chest, in which the parts wait. */
const CHEST_SLOTS = 32;

export const mostInChest = (itemId: string, index: GameIndex): number => CHEST_SLOTS * (index.items.get(itemId)?.stackSize ?? 1);

/** Ordinary inserters from the slowest. Before 2.0 the bulk one was called a stack inserter. */
export function inserterTiers({ inserters }: GameIndex): Inserter[] {
  const best = inserters.has('bulk-inserter') ? 'bulk-inserter' : 'stack-inserter';
  return ['inserter', 'fast-inserter', best].flatMap((id) => inserters.get(id) ?? []);
}

/** Gives crafting recipes this machine. Those that it cannot run, such as ones with fluids, keep the usual one. */
export function chooseAssembler(plan: ProductionPlan, index: GameIndex, machineId: string): ProductionPlan {
  const categories = new Set(index.dataset.machines.filter(({ id }) => isAssembler(id)).flatMap((machine) => machine.categories));
  const others = Object.entries(plan.machineChoices).filter(([category]) => !categories.has(category));
  const chosen = (index.machines.get(machineId)?.categories ?? []).map((category) => [category, machineId] as const);
  return { ...plan, machineChoices: Object.fromEntries([...others, ...chosen]) };
}
