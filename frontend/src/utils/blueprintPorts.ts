import type { BlueprintPort } from '../types/blueprint';

export interface PortGroup {
  itemId: string;
  perSecond: number;
  /** Belts or pipes that carry the item. */
  count: number;
}

/** Joins neighbouring belts with the same item, from west to east. */
export function groupPorts(ports: BlueprintPort[], isInput: boolean): PortGroup[] {
  const groups: PortGroup[] = [];
  for (const port of ports.filter((candidate) => candidate.isInput === isInput).sort((a, b) => a.x - b.x)) {
    const last = groups.at(-1);
    if (last?.itemId === port.itemId) {
      last.count += 1;
      last.perSecond += port.perSecond;
    } else {
      groups.push({ itemId: port.itemId, perSecond: port.perSecond, count: 1 });
    }
  }
  return groups;
}
