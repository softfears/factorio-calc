import type { FactoryLayout, LayoutGroup } from '../types/layout';

export interface Box {
  x: number;
  y: number;
  width: number;
  height: number;
}

/** Multiples of the canvas grid, so that dragging a group keeps its elements on it. */
const PADDING = 20;
export const GROUP_HEADER = 40;

/** Frame around the elements of a group; `undefined` when none of them is drawn. */
export function groupBox(group: LayoutGroup, boxOf: (nodeId: string) => Box | undefined): Box | undefined {
  const boxes = group.nodeIds.map(boxOf).filter((box) => box !== undefined);
  if (boxes.length === 0) return undefined;
  const x = Math.min(...boxes.map((box) => box.x)) - PADDING;
  const y = Math.min(...boxes.map((box) => box.y)) - PADDING - GROUP_HEADER;
  return {
    x,
    y,
    width: Math.max(...boxes.map((box) => box.x + box.width)) + PADDING - x,
    height: Math.max(...boxes.map((box) => box.y + box.height)) + PADDING - y,
  };
}

/** Groups by which the backend recognises lines of building parts. */
export const PARTS_LINE = 'group/parts-line-';
/** A factory of parts that only has to fill its chests in time. Otherwise it is a line like any other. */
export const PARTS_STOCK = `${PARTS_LINE}stock-`;

/** An element belongs to one group at most, so it leaves its previous one. */
export function addGroup(layout: FactoryLayout, nodeIds: string[], name: string, prefix = 'group/'): { layout: FactoryLayout; id: string } {
  const members = new Set(nodeIds);
  const remaining = (layout.groups ?? [])
    .map((group) => ({ ...group, nodeIds: group.nodeIds.filter((id) => !members.has(id)) }))
    .filter((group) => group.nodeIds.length > 0);
  const taken = new Set((layout.groups ?? []).map(({ id }) => id));
  let number = 1;
  while (taken.has(`${prefix}${number}`)) number += 1;
  const id = `${prefix}${number}`;
  return { layout: { ...layout, groups: [...remaining, { id, name, nodeIds }] }, id };
}

export function renameGroup(layout: FactoryLayout, id: string, name: string): FactoryLayout {
  return { ...layout, groups: layout.groups?.map((group) => (group.id === id ? { ...group, name } : group)) };
}
