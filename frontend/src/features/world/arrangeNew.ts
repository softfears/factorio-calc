import type { FactoryLayout } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { nodeSize } from '../planner/flowTypes';
import { autoLayout } from '../../utils/autoLayout';
import type { GameIndex } from '../../utils/gameIndex';
import { portsOf } from '../../utils/ports';

/** Arranges a drawing that was not on the canvas yet. It has no lanes of a main bus. */
export function arrangeNew(layout: FactoryLayout, plan: ProductionPlan, index: GameIndex): FactoryLayout {
  const nodes = new Map(layout.nodes.map((node) => [node.id, node]));
  return autoLayout(layout, (id) => {
    const node = nodes.get(id);
    if (!node) return { width: 0, height: 0 };
    const edges = layout.edges.filter((edge) => edge.source === id || edge.target === id);
    return nodeSize(node, portsOf(node, edges, index, plan, node.setup?.machineId));
  });
}
