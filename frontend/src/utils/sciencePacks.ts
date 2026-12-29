import type { FactoryLayout } from '../types/layout';
import type { ProductionPlan, ProductionTarget } from '../types/plan';
import type { GameIndex } from './gameIndex';
import { fromUnit, toUnit } from './format';
import { recipeWorks } from './plan';

export interface SciencePack {
  itemId: string;
  /** What players call it: the colour of the flask. */
  name: string;
  /** Made only here, which makes it the reason to build on this planet. */
  isLocal: boolean;
}

/** From the first pack of the game to the last one. */
const TIERS: [itemId: string, name: string][] = [
  ['automation-science-pack', 'Czerwony'],
  ['logistic-science-pack', 'Zielony'],
  ['military-science-pack', 'Wojskowy'],
  ['chemical-science-pack', 'Niebieski'],
  ['production-science-pack', 'Fioletowy'],
  ['utility-science-pack', 'Żółty'],
  ['space-science-pack', 'Kosmiczny'],
  ['metallurgic-science-pack', 'Metalurgiczny'],
  ['electromagnetic-science-pack', 'Elektromagnetyczny'],
  ['agricultural-science-pack', 'Rolniczy'],
  ['cryogenic-science-pack', 'Kriogeniczny'],
  ['promethium-science-pack', 'Prometowy'],
];

/** From the lowest tier to the highest. */
export const SCIENCE_PACK_IDS: readonly string[] = TIERS.map(([itemId]) => itemId);

/** Every science pack that can be made where the factory stands, from the lowest tier to the highest. */
export function sciencePacksFor(plan: ProductionPlan, index: GameIndex): SciencePack[] {
  const planet = plan.planetId === undefined ? undefined : index.planets.get(plan.planetId);
  return TIERS.flatMap(([itemId, name]) => {
    const recipes = index.recipesProducing(itemId).filter((recipe) => recipe.kind !== 'RECYCLING' && recipeWorks(plan, index, recipe));
    const isLocal = planet !== undefined && recipes.some(({ surfaces }) => surfaces?.includes(planet.surface));
    // Packs made of nothing but deliveries are better made where their ingredients are.
    const isPossible = recipes.length > 0 && (isLocal || !planet?.imports.includes(itemId));
    return isPossible ? [{ itemId, name, isLocal }] : [];
  });
}

/** Raises the targets of the plan to what the drawing is meant to deliver, for the items of the new factory only. Larger stocks win. */
export function targetsCovering(targets: ProductionTarget[], layout: FactoryLayout, made: ProductionTarget[]): ProductionTarget[] {
  const itemIds = made.map(({ itemId }) => itemId);
  const stocks = new Map(made.map(({ itemId, stock }) => [itemId, stock]));
  const drawn = (itemId: string) =>
    layout.nodes.reduce((sum, node) => sum + (node.type === 'SINK' && node.itemId === itemId ? (node.ratePerSecond ?? 0) : 0), 0);
  const known = new Set(targets.map(({ itemId }) => itemId));
  const added = itemIds.filter((id) => !known.has(id)).map((itemId): ProductionTarget => ({ itemId, amount: 0, unit: 'PER_MINUTE' }));
  return [...targets, ...added].map((target) => {
    const perSecond = itemIds.includes(target.itemId) ? drawn(target.itemId) : 0;
    const stock = Math.max(target.stock ?? 0, stocks.get(target.itemId) ?? 0) || undefined;
    const kept = stock === target.stock ? target : { ...target, stock };
    const isCovered = fromUnit(target.amount, target.unit) >= perSecond * (1 - 1e-9);
    return isCovered ? kept : { ...kept, amount: Number(toUnit(perSecond, target.unit).toPrecision(10)) };
  });
}
