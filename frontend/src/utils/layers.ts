import { Graph, layout as runDagre } from '@dagrejs/dagre';
import type { LayoutEdge, LayoutNode } from '../types/layout';

export interface Size {
  width: number;
  height: number;
}

/** Leaves room for the frame and the name of a group. */
const PART_GAP = 120;

/** Arranges the two parts on their own, so that a frame around one of them does not cover the other. */
export function arrangeApart(
  nodes: LayoutNode[],
  edges: LayoutEdge[],
  sizeOf: (nodeId: string) => Size,
  isFirst: (nodeId: string) => boolean,
  direction: 'RIGHT' | 'DOWN',
): { nodes: LayoutNode[] } & Size {
  const parts = [true, false].map((first) => nodes.filter(({ id }) => isFirst(id) === first)).filter((part) => part.length > 0);
  if (parts.length < 2) return arrangeInLayers(nodes, edges, sizeOf);
  let width = 0;
  let height = 0;
  const placed = parts.flatMap((part) => {
    const ids = new Set(part.map(({ id }) => id));
    const arranged = arrangeInLayers(part, edges.filter(({ source, target }) => ids.has(source) && ids.has(target)), sizeOf);
    const x = direction === 'RIGHT' && width > 0 ? width + PART_GAP : 0;
    const y = direction === 'DOWN' && height > 0 ? height + PART_GAP : 0;
    width = Math.max(width, x + arranged.width);
    height = Math.max(height, y + arranged.height);
    return arranged.nodes.map((node) => ({ ...node, x: node.x + x, y: node.y + y }));
  });
  return { nodes: placed, width, height };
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
