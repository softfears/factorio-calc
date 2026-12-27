import { Graph, layout as runDagre } from '@dagrejs/dagre';
import type { LayoutEdge, LayoutNode } from '../types/layout';

export interface Size {
  width: number;
  height: number;
}

/** Arranges elements in layers from the first producers on the left to the last consumers on the right, from (0, 0). */
export function arrangeInLayers(
  nodes: LayoutNode[],
  edges: LayoutEdge[],
  sizeOf: (nodeId: string) => Size,
): { nodes: LayoutNode[] } & Size {
  const graph = new Graph({ multigraph: true });
  graph.setGraph({ rankdir: 'LR', nodesep: 36, ranksep: 170, edgesep: 14, ranker: 'network-simplex' });
  graph.setDefaultEdgeLabel(() => ({}));
  nodes.forEach((node) => graph.setNode(node.id, { ...sizeOf(node.id) }));
  edges.forEach((edge) => graph.setEdge(edge.source, edge.target, {}, edge.id));
  runDagre(graph);
  let width = 0;
  let height = 0;
  const placed = nodes.map((node) => {
    const box = graph.node(node.id) as { x: number; y: number } & Size;
    width = Math.max(width, box.x + box.width / 2);
    height = Math.max(height, box.y + box.height / 2);
    return { ...node, x: Math.round(box.x - box.width / 2), y: Math.round(box.y - box.height / 2) };
  });
  return { nodes: placed, width, height };
}
