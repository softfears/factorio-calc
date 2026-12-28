import type { ProductionPlan } from '../types/plan';
import type { GameIndex } from './gameIndex';

const PLATFORM = 'space-platform';

/** What can cover the ground of this plan, slowest first. Nobody walks on a space platform, so there is no choice there. */
export function flooringsFor({ planetId }: ProductionPlan, index: GameIndex) {
  const isPlatform = planetId !== undefined && index.planets.get(planetId)?.surface === PLATFORM;
  return isPlatform ? [] : index.dataset.floorings;
}

/** The chosen flooring, if it can be used where the factory stands. */
export const flooringOf = (plan: ProductionPlan, index: GameIndex) => flooringsFor(plan, index).find(({ id }) => id === plan.flooringId);
