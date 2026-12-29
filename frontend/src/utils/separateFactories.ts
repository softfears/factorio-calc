import type { FactoryLayout } from '../types/layout';
import { separateSmelting } from './smeltingGroup';

/** Elements that work together without anything from the rest of the drawing. */
export interface SeparateFactory {
  id: string;
  name: string;
  nodeIds: ReadonlySet<string>;
}

/** Splits a drawing into factories that share neither a connection nor a frame, in the order in which they were added. */
export function separateFactories(layout: FactoryLayout): SeparateFactory[] {
  const parents = new Map(layout.nodes.map(({ id }) => [id, id]));
  const rootOf = (id: string): string => {
    let root = id;
    for (let parent = parents.get(root); parent !== undefined && parent !== root; parent = parents.get(root)) root = parent;
    parents.set(id, root);
    return root;
  };
  const join = (one: string, other: string) => parents.set(rootOf(other), rootOf(one));
  layout.edges.forEach(({ source, target }) => join(source, target));
  layout.groups?.forEach(({ nodeIds: [first, ...rest] }) => rest.forEach((id) => first !== undefined && join(first, id)));
  const parts = new Map<string, Set<string>>();
  for (const { id } of layout.nodes) {
    const root = rootOf(id);
    parts.set(root, (parts.get(root) ?? new Set()).add(id));
  }
  const smelting = separateSmelting(layout);
  return [...parts.values()].map((nodeIds, position) => {
    const frame = layout.groups?.find((group) => group.nodeIds.some((id) => nodeIds.has(id) && !smelting.has(id)));
    return { id: [...nodeIds][0] ?? '', name: frame?.name ?? `Fabryka ${position + 1}`, nodeIds };
  });
}
