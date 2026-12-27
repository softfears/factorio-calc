import type { FactoryLayout } from '../types/layout';
import { arrangeInLayers } from './layers';
import { freePlace, snap, type SizeOf } from './layoutEdit';

const GAP = 160;

/**
 * Puts new elements to the left of what they supply, without moving or covering anything drawn before.
 * A chain that supplies nothing yet ends at the given point.
 */
export function placeAdded(layout: FactoryLayout, addedIds: string[], sizeOf: SizeOf, end?: { x: number; y: number }): FactoryLayout {
  const added = new Set(addedIds);
  if (added.size === 0) return layout;
  const old = { ...layout, nodes: layout.nodes.filter(({ id }) => !added.has(id)) };
  const inner = layout.edges.filter(({ source, target }) => added.has(source) && added.has(target));
  const sizes = new Map(layout.nodes.map((node) => [node.id, sizeOf(node, layout)]));
  const chain = arrangeInLayers(
    layout.nodes.filter(({ id }) => added.has(id)),
    inner,
    (id) => sizes.get(id) ?? { width: 0, height: 0 },
  );
  const suppliedIds = new Set(layout.edges.filter(({ source, target }) => added.has(source) && !added.has(target)).map(({ target }) => target));
  const supplied = old.nodes.filter(({ id }) => suppliedIds.has(id));
  const neighbours = supplied.length > 0 ? supplied : old.nodes;
  const left = neighbours.length > 0 ? Math.min(...neighbours.map(({ x }) => x)) : 0;
  const middle = neighbours.reduce((sum, { y }) => sum + y, 0) / Math.max(1, neighbours.length);
  const right = end && supplied.length === 0 ? end.x : left - GAP;
  const at = { x: right - chain.width, y: (end && supplied.length === 0 ? end.y : middle) - chain.height / 2 };
  const place = freePlace(old, { nodes: chain.nodes, edges: inner }, at, sizeOf);
  const positions = new Map(chain.nodes.map(({ id, x, y }) => [id, { x: snap(x + place.x), y: snap(y + place.y) }]));
  return { ...layout, nodes: layout.nodes.map((node) => ({ ...node, ...positions.get(node.id) })) };
}
