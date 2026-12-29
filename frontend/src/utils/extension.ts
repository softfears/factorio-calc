import type { ProductionTarget } from '../types/plan';
import type { FactoryLayout } from '../types/layout';
import type { BaseSummary } from '../types/world';
import { fromUnit, toUnit } from './format';
import { isLaboratoryWork, packsOfWork } from './laboratoryWork';
import { withLaboratories } from './research';
import { SCIENCE_PACK_IDS } from './sciencePacks';

/** Group of the machines that came from an uploaded world. */
export const BASE_GROUP = 'group/base-';

/** Elements of the drawing that already stand in the player's world. */
export const baseNodes = (layout: FactoryLayout): ReadonlySet<string> =>
  new Set((layout.groups ?? []).filter(({ id }) => id.startsWith(BASE_GROUP)).flatMap(({ nodeIds }) => nodeIds));

/** Smaller differences come from rounding. */
const LEAST = 0.05;

export interface Extension {
  targets: ProductionTarget[];
  /** Science packs that new laboratories take from the base. */
  imports: string[];
  /** What the new factory makes of every pack, per minute. */
  made: { itemId: string; perMinute: number }[];
  /** Science per minute of the new laboratories. */
  laboratories: number;
}

const perMinuteOf = ({ amount, unit }: ProductionTarget) => toUnit(fromUnit(amount, unit), 'PER_MINUTE');

/** Packs per minute that the laboratories of the base and of earlier extensions can use up. */
export function laboratoriesSoFar(base: BaseSummary, targets: readonly ProductionTarget[]): number {
  // The world does not say how fast the laboratories are when nothing is being researched.
  const present = base.laboratories === 0 ? 0 : base.laboratoriesPerMinute || Infinity;
  return targets.filter(({ itemId }) => isLaboratoryWork(itemId)).reduce((sum, target) => sum + perMinuteOf(target), present);
}

/**
 * What to add to a base so that all chosen packs come at one rate. The present laboratories go on with the packs they
 * have, and new ones use up as much as is new in every pack; the rest of a pack leaves the factory for the present ones.
 *
 * @param have  packs that the base gives per minute
 * @param cycle length of the research cycle for new laboratories; `undefined` without them
 * @param present packs per minute that the laboratories of the base can use up
 */
export function extensionOf(packs: readonly string[], have: ReadonlyMap<string, number>, perMinute: number, cycle?: number, present = Infinity): Extension {
  // Without any present laboratories the new ones need all of a pack, and it cannot come from two places.
  const isWhole = cycle !== undefined && present === 0;
  const made = packs
    .map((itemId) => ({ itemId, lacking: Number(Math.max(0, perMinute - (have.get(itemId) ?? 0)).toPrecision(4)) }))
    .filter(({ lacking }) => lacking >= LEAST)
    .map(({ itemId, lacking }) => ({ itemId, perMinute: isWhole ? perMinute : lacking }));
  const missing = Number((perMinute - present).toPrecision(4));
  if (cycle !== undefined && made.length === 0 && packs.length > 0 && missing >= LEAST) {
    return { targets: withLaboratories(packs, cycle, missing), imports: [...packs], made, laboratories: missing };
  }
  const asTargets = (list: typeof made) => list.map(({ itemId, perMinute: amount }): ProductionTarget => ({ itemId, amount, unit: 'PER_MINUTE' }));
  if (cycle === undefined || made.length === 0) return { targets: asTargets(made), imports: [], made, laboratories: 0 };
  const isMade = new Set(made.map(({ itemId }) => itemId));
  // Research takes the simpler packs as well, chosen or not.
  const imports = [...new Set([...have.keys(), ...packs])].filter((itemId) => !isMade.has(itemId) && (have.get(itemId) ?? 0) >= LEAST);
  const laboratories = Math.min(...made.map((pack) => pack.perMinute), ...imports.map((itemId) => have.get(itemId) ?? 0));
  const left = made.map((pack) => ({ ...pack, perMinute: Number((pack.perMinute - laboratories).toPrecision(4)) })).filter((pack) => pack.perMinute >= LEAST);
  const taken = SCIENCE_PACK_IDS.filter((itemId) => isMade.has(itemId) || imports.includes(itemId));
  return { targets: [...withLaboratories(taken, cycle, laboratories), ...asTargets(left)], imports, made, laboratories };
}

/** Packs per minute from the base and from everything that this project has already added to it. */
export function packsSoFar(base: BaseSummary, targets: readonly ProductionTarget[], layout: FactoryLayout | undefined): Map<string, number> {
  const have = new Map(base.packs.map(({ itemId, perMinute }) => [itemId, perMinute]));
  const present = baseNodes(layout ?? { nodes: [], edges: [] });
  const added = new Set(layout?.nodes.filter(({ id }) => !present.has(id)).map(({ recipeId }) => recipeId));
  for (const target of targets) {
    const { itemId } = target;
    const perMinute = perMinuteOf(target);
    // New laboratories use up packs of the extension, but also of the base, which are counted already.
    const packs = isLaboratoryWork(itemId) ? SCIENCE_PACK_IDS.filter((id) => added.has(id) && packsOfWork(itemId).includes(id)) : [itemId];
    packs.filter((id) => have.has(id)).forEach((id) => have.set(id, (have.get(id) ?? 0) + perMinute));
  }
  return have;
}
