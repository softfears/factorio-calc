import type { LayoutEdge, LayoutNode } from '../types/layout';
import type { ProductionPlan } from '../types/plan';
import type { Machine, Recipe } from '../types/gameData';
import type { GameIndex } from './gameIndex';
import { usualFuel } from './plan';

/** Items that can enter and leave an element of the diagram. The item id is also the id of its connector. */
export interface Ports {
  inputs: string[];
  outputs: string[];
}

function netAmounts(recipe: Recipe): Map<string, number> {
  const amounts = new Map<string, number>();
  const add = (item: string, amount: number) => amounts.set(item, (amounts.get(item) ?? 0) + amount);
  recipe.ingredients.forEach((ingredient) => add(ingredient.item, -ingredient.amount));
  recipe.products.forEach((product) => add(product.item, product.amount * (product.probability ?? 1)));
  return amounts;
}

function fuelOf(recipe: Recipe, machine: Machine | undefined, plan: ProductionPlan, index: GameIndex): string | undefined {
  if (!plan.includeFuel || machine?.energy.type !== 'BURNER') return undefined;
  if (plan.power?.fuelItemId && (recipe.kind === 'BOILING' || recipe.kind === 'HEATING')) return plan.power.fuelItemId;
  return machine.energy.fuelCategories
    ?.map((category) => usualFuel(plan, index, category))
    .find((item) => item !== undefined);
}

/**
 * Connectors of a node: what its recipe consumes and makes, plus the fuel of its machine. Items of existing
 * connections are always included, so no connection loses its end while the analysis is on its way.
 */
export function portsOf(
  node: LayoutNode,
  edges: LayoutEdge[],
  index: GameIndex,
  plan: ProductionPlan,
  machineId?: string,
): Ports {
  const inputs = new Set<string>();
  const outputs = new Set<string>();
  if ((node.type === 'SOURCE' || node.type === 'BUS') && node.itemId) outputs.add(node.itemId);
  if ((node.type === 'SINK' || node.type === 'BUS') && node.itemId) inputs.add(node.itemId);
  const recipe = node.recipeId ? index.recipes.get(node.recipeId) : undefined;
  if (recipe) {
    netAmounts(recipe).forEach((amount, item) => {
      if (amount < 0) inputs.add(item);
      if (amount > 0) outputs.add(item);
    });
    const fuel = fuelOf(recipe, machineId ? index.machines.get(machineId) : undefined, plan, index);
    if (fuel) inputs.add(fuel);
  }
  for (const edge of edges) {
    if (edge.target === node.id) inputs.add(edge.itemId);
    if (edge.source === node.id) outputs.add(edge.itemId);
  }
  return { inputs: [...inputs], outputs: [...outputs] };
}

export interface ConnectionEnds {
  source: string | null;
  target: string | null;
  sourceHandle?: string | null;
  targetHandle?: string | null;
}

/** A connection is a real dependency only when both ends handle the same item. */
export function isRealDependency(ends: ConnectionEnds): boolean {
  return (
    ends.source !== null &&
    ends.target !== null &&
    ends.source !== ends.target &&
    typeof ends.sourceHandle === 'string' &&
    ends.sourceHandle === ends.targetHandle
  );
}

export function edgeId(source: string, target: string, itemId: string): string {
  return `${source}>${target}>${itemId}`;
}
