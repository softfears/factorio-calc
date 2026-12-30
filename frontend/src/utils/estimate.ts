import type { Amount } from '../types/calculation';
import type { FactoryLayout, LayoutAnalysis } from '../types/layout';
import type { GameIndex } from './gameIndex';

/** Something to place in the game. */
export interface BuildEntry {
  id: string;
  needed: number;
  built: number;
}

export interface BuildList {
  machines: BuildEntry[];
  modules: BuildEntry[];
  beacons: BuildEntry[];
  accumulators: BuildEntry[];
}

const sorted = (entries: Map<string, BuildEntry>) => [...entries.values()].sort((a, b) => b.needed - a.needed);

function add(entries: Map<string, BuildEntry>, id: string, needed: number, built: number) {
  const entry = entries.get(id) ?? { id, needed: 0, built: 0 };
  entries.set(id, { id, needed: entry.needed + needed, built: entry.built + built });
}

/** Machines and their equipment in the whole drawing or in the chosen part of it. */
export function buildList(
  layout: FactoryLayout,
  analysis: LayoutAnalysis,
  index: GameIndex,
  scope?: ReadonlySet<string>,
): BuildList {
  const states = new Map(analysis.nodes.map((state) => [state.id, state]));
  const none = () => new Map<string, BuildEntry>();
  const [machines, modules, beacons, accumulators] = [none(), none(), none(), none()];
  for (const node of layout.nodes) {
    const state = states.get(node.id);
    if (!state?.machineId || !node.machineCount || (scope && !scope.has(node.id))) continue;
    const built = Math.min(node.builtCount ?? 0, node.machineCount);
    add(machines, state.machineId, node.machineCount, built);
    if (state.accumulators > 0 && index.dataset.accumulator) {
      const ready = Math.floor((state.accumulators * built) / node.machineCount);
      add(accumulators, index.dataset.accumulator.id, state.accumulators, ready);
    }
    state.setup?.modules?.forEach(({ moduleId, count }) => add(modules, moduleId, count * (node.machineCount ?? 0), count * built));
    state.setup?.beacons?.forEach(({ beaconId, count, sharedBy = 1, modules: inside }) => {
      const [needed, ready] = [Math.ceil((count * (node.machineCount ?? 0)) / sharedBy), Math.floor((count * built) / sharedBy)];
      add(beacons, beaconId, needed, ready);
      inside.forEach((module) => add(modules, module.moduleId, module.count * needed, module.count * ready));
    });
  }
  return { machines: sorted(machines), modules: sorted(modules), beacons: sorted(beacons), accumulators: sorted(accumulators) };
}

/** Direct ingredients of everything still to be built, by the default recipe of each thing. */
export function missingIngredients(list: BuildList, index: GameIndex): BuildEntry[] {
  const total = new Map<string, BuildEntry>();
  for (const { id, needed, built } of [...list.machines, ...list.modules, ...list.beacons, ...list.accumulators]) {
    const recipes = index.recipesProducing(id).filter(({ kind }) => kind === 'CRAFTING');
    const recipe = recipes.find((candidate) => candidate.id === index.dataset.defaults.recipes[id]) ?? recipes[0];
    const made = recipe?.products.find(({ item }) => item === id)?.amount;
    if (!recipe || !made || needed <= built) continue;
    recipe.ingredients.forEach(({ item, amount }) => add(total, item, (amount * (needed - built)) / made, 0));
  }
  return sorted(total);
}

/** Streams across the border of the whole drawing, or of a part of it, with all its machines working. */
export interface ScopeBalance {
  /** Made here and used by nobody here. */
  products: Amount[];
  /** Used here and made by nobody here, or topped up by a delivery drawn here. */
  external: Amount[];
  /** Made here, but less than is used here, even with the deliveries drawn here. */
  shortages: Amount[];
}

const NOTICEABLE = 1e-3;

/** How many times what the targets need a machine may take before it counts as a shortage. Follows the backend. */
const RESERVE = 4;

/** Differences below this share come from rounding, not from the factory. */
const REACHED = 0.9999;

export const reachesTarget = ({ delivered, demanded }: LayoutAnalysis['targets'][number]): boolean => delivered >= demanded * REACHED;

export const reachesTargets = ({ targets }: LayoutAnalysis): boolean => targets.length > 0 && targets.every(reachesTarget);

/** A target is missed or, without targets, machines lack something. A factory that only has little in reserve is fine. */
export const needsFitting = (layout: FactoryLayout, analysis: LayoutAnalysis): boolean =>
  !reachesTargets(analysis) && (analysis.targets.length > 0 || scopeBalance(layout, analysis).shortages.length > 0);

export function scopeBalance(layout: FactoryLayout, analysis: LayoutAnalysis, scope?: ReadonlySet<string>): ScopeBalance {
  const machines = new Set(layout.nodes.filter(({ id, type }) => type === 'MACHINES' && (!scope || scope.has(id))).map(({ id }) => id));
  const made = new Map<string, number>();
  const used = new Map<string, number>();
  const sum = (totals: Map<string, number>, amounts: Amount[]) =>
    amounts.forEach(({ itemId, perSecond }) => totals.set(itemId, (totals.get(itemId) ?? 0) + perSecond));
  for (const state of analysis.nodes) {
    if (!machines.has(state.id)) continue;
    sum(made, state.fullOutputs);
    // One machine is often far more than the targets need, and nobody has to keep it busy then.
    const share = reachesTargets(analysis) ? Math.min(1, RESERVE * state.utilization) : 1;
    sum(used, state.fullInputs.map(({ itemId, perSecond }) => ({ itemId, perSecond: perSecond * share })));
  }
  const deliveries = new Map<string, number>();
  for (const { id, type, itemId, ratePerSecond = Infinity } of layout.nodes) {
    if (type === 'SOURCE' && itemId && (!scope || scope.has(id))) deliveries.set(itemId, (deliveries.get(itemId) ?? 0) + ratePerSecond);
  }
  const gaps = [...used]
    .map(([itemId, perSecond]) => ({ itemId, perSecond: perSecond - (made.get(itemId) ?? perSecond) }))
    .filter(({ itemId, perSecond }) => perSecond > NOTICEABLE * (used.get(itemId) ?? 1));
  const amounts = (totals: Map<string, number>, keep: (itemId: string) => boolean) =>
    [...totals].filter(([itemId, perSecond]) => perSecond > 0 && keep(itemId)).map(([itemId, perSecond]) => ({ itemId, perSecond }));
  return {
    products: amounts(made, (id) => !used.has(id)),
    external: [
      ...amounts(used, (id) => !made.has(id)),
      ...gaps
        .map(({ itemId, perSecond }) => ({ itemId, perSecond: Math.min(perSecond, deliveries.get(itemId) ?? 0) }))
        .filter(({ perSecond }) => perSecond > 0),
    ],
    shortages: gaps
      .map(({ itemId, perSecond }) => ({ itemId, perSecond: perSecond - (deliveries.get(itemId) ?? 0) }))
      .filter(({ itemId, perSecond }) => perSecond > NOTICEABLE * (used.get(itemId) ?? 1)),
  };
}
