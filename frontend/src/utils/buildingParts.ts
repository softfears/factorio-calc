import type { Inserter } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import type { ProductionPlan, ProductionTarget, RateUnit } from '../types/plan';
import { beltTiers } from './belts';
import type { GameIndex } from './gameIndex';
import { fromUnit, toUnit } from './format';
import { PARTS_LINE } from './groups';
import { activeRecipe, recipeWorks } from './plan';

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

/** Players look for red and yellow inserters in one place, for blue ones in another. All others are the strongest ones. */
const INSERTER_SECTIONS = [
  ['burner-inserter', 'inserter', 'long-handed-inserter'],
  ['fast-inserter', 'filter-inserter'],
];

/** Kinds of parts that a line keeps apart. */
function sectionsOf(groups: PartGroup[]): string[][] {
  const known = new Set(INSERTER_SECTIONS.flat());
  return groups.flatMap(({ itemIds }) => {
    if (!itemIds.some((id) => known.has(id))) return [itemIds];
    return [...INSERTER_SECTIONS.map((section) => itemIds.filter((id) => section.includes(id))), itemIds.filter((id) => !known.has(id))];
  });
}

/**
 * A line beside another factory: furnaces of its own, power from outside, and machines that never wait for ingredients.
 * Every kind of parts is a plan of its own, so it becomes a separate section with everything that it needs.
 */
export function partsLinePlans(plan: ProductionPlan, parts: PartStock, rates: PartRates, index: GameIndex): ProductionPlan[] {
  const targets = lineTargets(parts, rates, index);
  return sectionsOf(partGroupsFor(plan, index))
    .map((section) => targets.filter(({ itemId }) => section.includes(itemId)))
    .filter((own) => own.length > 0)
    .map((own) => withPipedFluids({ ...plan, targets: own, importedItems: ownImports(plan, index), smelting: 'INCLUDED', power: undefined }));
}

/** What a factory of parts still gets from outside: only fluids and what cannot be made here. It never takes plates that were meant for the main factory. */
export function ownImports(plan: ProductionPlan, index: GameIndex): string[] {
  return plan.importedItems.filter((itemId) => index.isFluid(itemId) || activeRecipe({ ...plan, importedItems: [] }, index, itemId) === undefined);
}

interface DrawnLine {
  parts: PartStock;
  rates: PartRates;
  /** Goals of everything beside the line. */
  others: ProductionTarget[];
}

/** The line that is already on the drawing, so that a new scheme draws it as a line again and not as a part of the main factory. */
export function drawnLineOf(layout: FactoryLayout | undefined, targets: ProductionTarget[], unit: RateUnit): DrawnLine | undefined {
  const members = new Set(layout?.groups?.filter(({ id }) => id.startsWith(PARTS_LINE)).flatMap(({ nodeIds }) => nodeIds));
  const sinks = (layout?.nodes ?? []).filter(({ type }) => type === 'SINK');
  const rateOf = (itemId: string, isInLine: boolean) =>
    sinks.reduce((sum, node) => sum + (node.itemId === itemId && members.has(node.id) === isInLine ? (node.ratePerSecond ?? 0) : 0), 0);
  const parts = new Map<string, number | undefined>();
  const amounts = new Map<string, number>();
  const others = targets.flatMap((target): ProductionTarget[] => {
    const inLine = rateOf(target.itemId, true);
    if (inLine === 0) return [target];
    const beside = rateOf(target.itemId, false);
    parts.set(target.itemId, target.stock);
    // Whatever the user has asked for since then is meant for the line, unless the factory makes the item as well.
    amounts.set(target.itemId, Number(toUnit(beside > 0 ? inLine : fromUnit(target.amount, target.unit), unit).toPrecision(10)));
    return beside > 0 ? [{ itemId: target.itemId, amount: Number(toUnit(beside, target.unit).toPrecision(10)), unit: target.unit }] : [];
  });
  return parts.size > 0 && others.length > 0 ? { parts, rates: { unit, amounts }, others } : undefined;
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
