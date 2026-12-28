import type { ProductionPlan, RobotNetwork } from '../types/plan';
import type { GameIndex } from './gameIndex';

const PLATFORM = 'space-platform';

/** Robots cannot fly on a space platform, and old datasets do not describe roboports. */
export function hasRobots({ planetId }: ProductionPlan, index: GameIndex): boolean {
  const isPlatform = planetId !== undefined && index.planets.get(planetId)?.surface === PLATFORM;
  return !isPlatform && index.dataset.roboport !== undefined;
}

/** Whether robots bring things to chests, and not only repair. */
export const carryItems = (network: RobotNetwork): boolean => network === 'TRANSPORT' || network === 'WORKSHOP';

/** The chosen network, if there can be one where the factory stands. */
export const robotsOf = (plan: ProductionPlan, index: GameIndex): RobotNetwork => (hasRobots(plan, index) ? (plan.robots ?? 'NONE') : 'NONE');
