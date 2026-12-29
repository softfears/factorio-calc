import type { Item, Recipe } from '../types/gameData';
import type { FactoryLayout, LayoutNode } from '../types/layout';
import type { LaboratoryScheme, ModuleSelection, ProductionPlan, ProductionTarget } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { laboratoryWorkId, WORK_PREFIX } from './laboratoryWork';
import { compactSetup, withEntry } from './plan';
import { chosenMachine } from './smelting';

/** Recipe category of laboratories. */
export const RESEARCH = 'research';
/** Every technology is a recipe with this prefix. */
const TECHNOLOGY_PREFIX = `${RESEARCH}:`;
/** Length of the research cycle when no technology tells more. */
const USUAL_CYCLE = 60;
/** A cycle that fewer technologies fit in is not worth offering. */
const LEAST_COVERAGE = 0.5;
/** Part of the technologies that the laboratories keep up with unless the user wants more. */
const USUAL_COVERAGE = 0.85;

export const isLab = ({ type, recipeId }: Pick<LayoutNode, 'type' | 'recipeId'>) =>
  type === 'MACHINES' && recipeId !== undefined && [TECHNOLOGY_PREFIX, WORK_PREFIX].some((prefix) => recipeId.startsWith(prefix));

/** The same drawing with as many laboratories as in the other one. */
export const withLaboratoriesOf = (layout: FactoryLayout, other: FactoryLayout): FactoryLayout => {
  const counts = new Map(other.nodes.filter(isLab).map(({ id, machineCount }) => [id, machineCount]));
  return { ...layout, nodes: layout.nodes.map((node) => (counts.has(node.id) ? { ...node, machineCount: counts.get(node.id) } : node)) };
};

/** There are far more technologies than products, so lists of items end with them. */
export const researchLast = (items: readonly Item[]): Item[] =>
  [...items].sort((a, b) => Number(a.type === 'RESEARCH') - Number(b.type === 'RESEARCH'));

/** Technologies that need nothing but the given packs. */
const technologiesFor = (index: GameIndex, packs: ReadonlySet<string>): Recipe[] =>
  index.dataset.recipes.filter(({ kind, ingredients }) => kind === 'RESEARCH' && ingredients.every(({ item }) => packs.has(item)));

export interface ResearchCycle {
  seconds: number;
  /** Technologies whose cycle is not longer: the laboratories use up all packs whichever of them is researched. */
  technologies: number;
}

/** Lengths of the research cycle worth building for, the longest first: that one keeps up with every technology of these packs. */
export function researchCycles(index: GameIndex, packs: ReadonlySet<string>): ResearchCycle[] {
  const times = technologiesFor(index, packs).map(({ seconds }) => seconds);
  if (times.length === 0) return [{ seconds: USUAL_CYCLE, technologies: 0 }];
  return [...new Set(times)]
    .sort((a, b) => b - a)
    .map((seconds) => ({ seconds, technologies: times.filter((time) => time <= seconds).length }))
    .filter(({ technologies }) => technologies >= times.length * LEAST_COVERAGE);
}

/** The shortest cycle that suits nearly every technology. The few slower ones would need up to twice as many laboratories, which stand the rest of the time. */
export const usualCycle = (cycles: readonly ResearchCycle[]): number => {
  const all = cycles[0]?.technologies ?? 0;
  return cycles.findLast(({ technologies }) => technologies >= all * USUAL_COVERAGE)?.seconds ?? USUAL_CYCLE;
};

/** Laboratories ask for the packs themselves, as many of each as the factory makes. */
export const withLaboratories = (packs: readonly string[], cycle: number, perMinute: number): ProductionTarget[] =>
  packs.length === 0 ? [] : [{ itemId: laboratoryWorkId(packs, cycle), amount: perMinute, unit: 'PER_MINUTE' }];

export const hasBeacons = (scheme: LaboratoryScheme | undefined) => scheme === 'SHARED_BEACONS' || scheme === 'BEACON_ROWS' || scheme === 'BEACON_RING';

/** Modules in the beacons around the laboratories. How many beacons there are follows from the arrangement. */
export function withBeaconModules(plan: ProductionPlan, index: GameIndex, modules: ModuleSelection[] | undefined): ProductionPlan {
  const machine = chosenMachine(plan, index, RESEARCH);
  const beacon = index.dataset.beacons[0];
  if (!machine || !beacon) return plan;
  const setup = { ...plan.machineSetups[machine.id], beacons: modules && [{ beaconId: beacon.id, count: 1, modules }] };
  return { ...plan, machineSetups: withEntry(plan.machineSetups, machine.id, compactSetup(setup)) };
}

/** Without beacons in the arrangement the laboratories must not count on any. */
export function withLaboratoryScheme(plan: ProductionPlan, index: GameIndex, laboratoryScheme: LaboratoryScheme): ProductionPlan {
  const arranged = { ...plan, laboratoryScheme };
  return hasBeacons(laboratoryScheme) ? arranged : withBeaconModules(arranged, index, undefined);
}
