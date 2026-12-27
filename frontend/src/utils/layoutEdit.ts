import type { FactoryLayout, LayoutEdge, LayoutNode } from '../types/layout';
import { groupBox } from './groups';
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

/** Connections of a removed node go with it. Removing a group leaves its elements. */
export function removeElements(layout: FactoryLayout, nodeIds: string[], edgeIds: string[]): FactoryLayout {
  const nodes = new Set(nodeIds);
  const edges = new Set(edgeIds);
  const groups = layout.groups
    ?.filter((group) => !nodes.has(group.id))
    .map((group) => ({ ...group, nodeIds: group.nodeIds.filter((id) => !nodes.has(id)) }))
    .filter((group) => group.nodeIds.length > 0);
  return {
    ...layout,
    groups,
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

/** Lane of the main bus that carries the item. */
export const laneOf = (layout: FactoryLayout, itemId: string): LayoutNode | undefined =>
  layout.nodes.find((node) => node.type === 'BUS' && node.itemId === itemId);

export type SizeOf = (node: LayoutNode, layout: FactoryLayout) => { width: number; height: number };

const FREE_SPACE = 60;

/** The given place, or the first free one below it. */
export function freePlace(layout: FactoryLayout, fragment: FactoryLayout, at: { x: number; y: number }, sizeOf: SizeOf) {
  const right = at.x + Math.max(...fragment.nodes.map((node) => node.x + sizeOf(node, fragment).width));
  const height = Math.max(...fragment.nodes.map((node) => node.y + sizeOf(node, fragment).height));
  const boxes = new Map(layout.nodes.map((node) => [node.id, { x: node.x, y: node.y, ...sizeOf(node, layout) }]));
  const frames = (layout.groups ?? []).map((group) => groupBox(group, (id) => boxes.get(id))).filter((box) => box !== undefined);
  const obstacles = [...boxes.values(), ...frames]
    .filter((box) => box.x < right + FREE_SPACE && box.x + box.width + FREE_SPACE > at.x)
    .sort((a, b) => a.y - b.y);
  let y = at.y;
  for (const box of obstacles) {
    if (box.y < y + height + FREE_SPACE && box.y + box.height + FREE_SPACE > y) y = box.y + box.height + FREE_SPACE;
  }
  return { x: at.x, y };
}

interface InsertOptions {
  /** Replaces deliveries and outlets of items that the main bus carries with connections to it. */
  joinBus: boolean;
  sizeOf: SizeOf;
}

/** Adds a separate piece of a factory, such as a blueprint, near the given point without covering anything. */
export function insertFragment(
  layout: FactoryLayout,
  fragment: FactoryLayout,
  at: { x: number; y: number },
  { joinBus, sizeOf }: InsertOptions,
): { layout: FactoryLayout; ids: string[] } {
  const taken = new Set(layout.nodes.map(({ id }) => id.split('/', 1)[0]));
  let number = 1;
  while (taken.has(`part-${number}`)) number += 1;

  const joined = new Map<string, string>();
  if (joinBus) {
    for (const { id, type, itemId } of fragment.nodes) {
      const lane = (type === 'SOURCE' || type === 'SINK') && itemId ? laneOf(layout, itemId) : undefined;
      if (lane) joined.set(id, lane.id);
    }
  }
  const kept = fragment.nodes.filter(({ id }) => !joined.has(id));
  const left = Math.min(...kept.map(({ x }) => x));
  const top = Math.min(...kept.map(({ y }) => y));
  const piece = { ...fragment, nodes: kept.map((node) => ({ ...node, x: node.x - left, y: node.y - top })) };
  const place = freePlace(layout, piece, at, sizeOf);

  const idOf = (id: string) => joined.get(id) ?? `part-${number}/${id}`;
  const added = piece.nodes.map((node) => ({ ...node, id: idOf(node.id), x: snap(node.x + place.x), y: snap(node.y + place.y) }));
  const edges = fragment.edges.map((edge) => {
    const [source, target] = [idOf(edge.source), idOf(edge.target)];
    return { ...edge, id: edgeId(source, target, edge.itemId), source, target };
  });
  const groups = (fragment.groups ?? []).map((group) => ({ ...group, id: idOf(group.id), nodeIds: group.nodeIds.map(idOf) }));
  return {
    layout: {
      ...layout,
      nodes: [...layout.nodes, ...added],
      edges: [...layout.edges, ...edges],
      groups: [...(layout.groups ?? []), ...groups],
    },
    ids: added.map(({ id }) => id),
  };
}
