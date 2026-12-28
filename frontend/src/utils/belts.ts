import type { Belt } from '../types/gameData';
import type { FactoryLayout } from '../types/layout';
import type { ProductionPlan } from '../types/plan';
import { isBus } from './bus';
import type { GameIndex } from './gameIndex';

/** Belt tiers from the slowest. */
export const beltTiers = (belts: readonly Belt[]): Belt[] => [...belts].sort((a, b) => a.itemsPerSecond - b.itemsPerSecond);

/** Belt of everything that does not name its own. */
export const planBeltId = ({ logistics }: Pick<ProductionPlan, 'logistics'>, index: GameIndex): string =>
  logistics.beltId ?? beltTiers(index.dataset.belts)[0]?.id ?? '';

export const isOnBelt = (itemId: string | undefined, index: GameIndex) => itemId !== undefined && !index.isFluid(itemId) && index.isTransported(itemId);

/** Belt tiers in the drawing. */
export function drawnBeltIds({ nodes, edges }: FactoryLayout, plan: ProductionPlan, index: GameIndex): Set<string> {
  const lines = [...nodes.filter(isBus), ...edges].filter(({ itemId }) => isOnBelt(itemId, index));
  return new Set(lines.map(({ beltId }) => beltId ?? planBeltId(plan, index)));
}

/** Before the plan gets other belts, writes the present ones into the lines that take theirs from the plan. */
export function keepBelts(layout: FactoryLayout, before: ProductionPlan, after: ProductionPlan, index: GameIndex): FactoryLayout {
  const beltId = planBeltId(before, index);
  if (beltId === planBeltId(after, index)) return layout;
  const keep = <T extends { itemId?: string; beltId?: string }>(line: T): T =>
    line.beltId === undefined && isOnBelt(line.itemId, index) ? { ...line, beltId } : line;
  return { ...layout, nodes: layout.nodes.map((node) => (isBus(node) ? keep(node) : node)), edges: layout.edges.map(keep) };
}
