import type { Item, Recipe } from '../types/gameData';
import type { LayoutNode } from '../types/layout';
import type { ProductionTarget } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { laboratoryWorkId, WORK_PREFIX } from './laboratoryWork';

/** Recipe category of laboratories. */
export const RESEARCH = 'research';
/** Every technology is a recipe with this prefix. */
const TECHNOLOGY_PREFIX = `${RESEARCH}:`;
/** Length of the research cycle when no technology tells more. */
const USUAL_CYCLE = 60;
/** A cycle that fewer technologies fit in is not worth offering. */
const LEAST_COVERAGE = 0.5;

export const isLab = ({ type, recipeId }: Pick<LayoutNode, 'type' | 'recipeId'>) =>
  type === 'MACHINES' && recipeId !== undefined && [TECHNOLOGY_PREFIX, WORK_PREFIX].some((prefix) => recipeId.startsWith(prefix));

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

/** Laboratories ask for the packs themselves, as many of each as the factory makes. */
export const withLaboratories = (packs: readonly string[], cycle: number, perMinute: number): ProductionTarget[] =>
  packs.length === 0 ? [] : [{ itemId: laboratoryWorkId(packs, cycle), amount: perMinute, unit: 'PER_MINUTE' }];
