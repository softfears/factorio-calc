import type { ProductionPlan } from '../types/plan';
import type { GameIndex } from './gameIndex';

export const DEFAULT_MARGIN = 6;
/** Below this a belt has no room to come up from under the defence. */
export const SMALLEST_MARGIN = 3;
export const LARGEST_MARGIN = 100;

const planetOf = ({ planetId }: ProductionPlan, index: GameIndex) => (planetId === undefined ? undefined : index.planets.get(planetId));

/** What can protect a factory of this plan. There is no choice where nothing attacks. */
export function defencesFor(plan: ProductionPlan, index: GameIndex) {
  const planet = planetOf(plan, index);
  return planet && !planet.enemies ? [] : index.dataset.defences;
}

/** Whether demolishers live there, whom no wall stops. */
export const hasDemolishers = (plan: ProductionPlan, index: GameIndex) => planetOf(plan, index)?.enemies === 'TERRITORIES';

/** The chosen defence, if the factory needs one where it stands. */
export function defenceOf(plan: ProductionPlan, index: GameIndex) {
  const known = new Set(defencesFor(plan, index).map(({ id }) => id));
  const buildingIds = plan.defence?.buildingIds.filter((id) => known.has(id)) ?? [];
  return plan.defence && buildingIds.length > 0 ? { ...plan.defence, buildingIds } : undefined;
}
