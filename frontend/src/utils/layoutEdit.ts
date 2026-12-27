import type { FactoryLayout, LayoutEdge, LayoutNode } from '../types/layout';
import { edgeId } from './ports';

/** Edits of the drawn factory. Each returns a new layout, so every step can be undone. */

export const EMPTY_LAYOUT: FactoryLayout = { nodes: [], edges: [] };

/** Snaps to the canvas grid. */
const GRID = 20;
export const snap = (value: number) => Math.round(value / GRID) * GRID;

function unusedId(layout: FactoryLayout): string {
  const taken = new Set(layout.nodes.map((node) => node.id));
  let number = layout.nodes.length + 1;
  while (taken.has(`node/${number}`)) number += 1;
  return `node/${number}`;
}

export function addNode(layout: FactoryLayout, node: Omit<LayoutNode, 'id'>): { layout: FactoryLayout; id: string } {
  const id = unusedId(layout);
  const placed = { ...node, id, x: snap(node.x), y: snap(node.y) };
  return { layout: { ...layout, nodes: [...layout.nodes, placed] }, id };
}

/** Repeating a connection changes nothing; more throughput comes from more lines. */
export function connect(layout: FactoryLayout, source: string, target: string, itemId: string): FactoryLayout {
  const exists = layout.edges.some(
    (edge) => edge.source === source && edge.target === target && edge.itemId === itemId,
  );
  if (exists) return layout;
  return { ...layout, edges: [...layout.edges, { id: edgeId(source, target, itemId), source, target, itemId, lines: 1 }] };
}

/** Connections of a removed node go with it. */
export function removeElements(layout: FactoryLayout, nodeIds: string[], edgeIds: string[]): FactoryLayout {
  const nodes = new Set(nodeIds);
  const edges = new Set(edgeIds);
  return {
    nodes: layout.nodes.filter((node) => !nodes.has(node.id)),
    edges: layout.edges.filter((edge) => !edges.has(edge.id) && !nodes.has(edge.source) && !nodes.has(edge.target)),
  };
}

export function changeNode(layout: FactoryLayout, id: string, change: Partial<LayoutNode>): FactoryLayout {
  return { ...layout, nodes: layout.nodes.map((node) => (node.id === id ? { ...node, ...change } : node)) };
}

export function changeEdge(layout: FactoryLayout, id: string, change: Partial<LayoutEdge>): FactoryLayout {
  return { ...layout, edges: layout.edges.map((edge) => (edge.id === id ? { ...edge, ...change } : edge)) };
}

/** `undefined` when no node really moved. */
export function moveNodes(
  layout: FactoryLayout,
  positions: ReadonlyMap<string, { x: number; y: number }>,
): FactoryLayout | undefined {
  let moved = false;
  const nodes = layout.nodes.map((node) => {
    const position = positions.get(node.id);
    if (!position || (position.x === node.x && position.y === node.y)) return node;
    moved = true;
    return { ...node, x: position.x, y: position.y };
  });
  return moved ? { ...layout, nodes } : undefined;
}
