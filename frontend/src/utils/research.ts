import type { Item, Recipe } from '../types/gameData';
import type { LayoutNode } from '../types/layout';
import type { ProductionTarget } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { SCIENCE_PACK_IDS } from './sciencePacks';

/** Recipe category of laboratories. */
export const RESEARCH = 'research';
/** Every technology is a recipe with this prefix. */
const PREFIX = `${RESEARCH}:`;
/** A side branch: few players see it as the next step. */
const SIDE_BRANCH = 'military-science-pack';

export const isLab = ({ type, recipeId }: Pick<LayoutNode, 'type' | 'recipeId'>) => type === 'MACHINES' && recipeId?.startsWith(PREFIX) === true;

/** There are far more technologies than products, so lists of items end with them. */
export const researchLast = (items: readonly Item[]): Item[] =>
  [...items].sort((a, b) => Number(a.type === 'RESEARCH') - Number(b.type === 'RESEARCH'));

/** The closest pack that the technology opens and that the factory does not make yet. */
function nextPack(technology: Recipe, packs: ReadonlySet<string>): number {
  const opened = (technology.research?.unlocks ?? []).filter((id) => !packs.has(id));
  const tiers = opened.map((id) => (id === SIDE_BRANCH ? SCIENCE_PACK_IDS.length : SCIENCE_PACK_IDS.indexOf(id)));
  return Math.min(Infinity, ...tiers);
}

/** Technologies that lead to a science pack that the factory does not make yet. */
export const nextTiers = (technologies: readonly Recipe[], packs: ReadonlySet<string>): Recipe[] => technologies.filter((technology) => nextPack(technology, packs) < Infinity);

/** Technologies that need nothing but the given packs, the most useful first: those that open the next pack, then those that use most packs. */
export function technologiesFor(index: GameIndex, packs: ReadonlySet<string>): Recipe[] {
  return index.dataset.recipes
    .filter(({ kind, ingredients }) => kind === 'RESEARCH' && ingredients.every(({ item }) => packs.has(item)))
    .map((technology) => ({ technology, tier: nextPack(technology, packs) }))
    .sort((a, b) => (a.tier === b.tier ? 0 : a.tier - b.tier) || b.technology.ingredients.length - a.technology.ingredients.length)
    .map(({ technology }) => technology);
}

/** Laboratories ask for the packs themselves; chosen packs that the technology does not use leave the factory as before. */
export function withResearch(targets: ProductionTarget[], technology: Recipe | undefined, perMinute: number): ProductionTarget[] {
  if (!technology) return targets;
  const used = new Set(technology.ingredients.map(({ item }) => item));
  return [{ itemId: technology.id, amount: perMinute, unit: 'PER_MINUTE' }, ...targets.filter(({ itemId }) => !used.has(itemId))];
}
