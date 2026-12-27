import { Graph, layout as runDagre } from '@dagrejs/dagre';
import type { FactoryLayout } from '../types/layout';

export interface Size {
  width: number;
  height: number;
}

/** Arranges the diagram from raw materials on the left to products on the right. */
export function autoLayout(layout: FactoryLayout, sizeOf: (nodeId: string) => Size): FactoryLayout {
  const graph = new Graph({ multigraph: true });
  graph.setGraph({ rankdir: 'LR', nodesep: 36, ranksep: 170, edgesep: 14, ranker: 'network-simplex' });
  graph.setDefaultEdgeLabel(() => ({}));
  layout.nodes.forEach((node) => graph.setNode(node.id, { ...sizeOf(node.id) }));
  layout.edges.forEach((edge) => graph.setEdge(edge.source, edge.target, {}, edge.id));
  runDagre(graph);
  return {
    ...layout,
    nodes: layout.nodes.map((node) => {
      const placed = graph.node(node.id) as { x: number; y: number } & Size;
      return { ...node, x: Math.round(placed.x - placed.width / 2), y: Math.round(placed.y - placed.height / 2) };
    }),
  };
}
