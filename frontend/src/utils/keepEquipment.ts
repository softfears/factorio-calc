import type { FactoryLayout, LayoutAnalysis } from '../types/layout';
import type { ProductionPlan } from '../types/plan';
import type { GameIndex } from './gameIndex';

/**
 * Elements without equipment of their own take it from the plan. Before the plan changes from `before` to `after`,
 * this writes the present equipment into those that would change, so that what is drawn stays as it is.
 */
export function keepEquipment(
  layout: FactoryLayout,
  analysis: LayoutAnalysis | undefined,
  before: ProductionPlan,
  after: ProductionPlan,
  index: GameIndex,
): FactoryLayout {
  const present = new Map(analysis?.nodes.map(({ id, setup }) => [id, setup]));
  const differs = <T>(first: Record<string, T>, second: Record<string, T>, key: string | undefined) =>
    key !== undefined && JSON.stringify(first[key]) !== JSON.stringify(second[key]);
  return {
    ...layout,
    nodes: layout.nodes.map((node) => {
      const recipe = node.recipeId ? index.recipes.get(node.recipeId) : undefined;
      const setup = present.get(node.id);
      if (!recipe || !setup) return node;
      const isAffected =
        recipe.categories.some((category) => differs(before.machineChoices, after.machineChoices, category)) ||
        differs(before.machineSetups, after.machineSetups, setup.machineId) ||
        differs(before.recipeSetups, after.recipeSetups, recipe.id);
      return isAffected ? { ...node, setup } : node;
    }),
  };
}
