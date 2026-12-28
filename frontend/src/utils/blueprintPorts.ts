import type { BlueprintPort, Edge } from '../types/blueprint';

export interface PortGroup {
  itemId: string;
  perSecond: number;
  /** Belts or pipes that carry the item. */
  count: number;
  edge: Edge;
}

export const isSideways = (edge: Edge) => edge === 'WEST' || edge === 'EAST';

/** Position along the edge, from west to east or from north to south. */
export const alongEdge = ({ x, y, edge }: BlueprintPort) => (isSideways(edge) ? y : x);

/** Joins neighbouring belts with the same item, edge by edge, from west to east or from north to south. */
export function groupPorts(ports: BlueprintPort[], isInput: boolean): PortGroup[] {
  const groups: PortGroup[] = [];
  const sorted = ports.filter((port) => port.isInput === isInput).sort((a, b) => a.edge.localeCompare(b.edge) || alongEdge(a) - alongEdge(b));
  for (const port of sorted) {
    const last = groups.at(-1);
    if (last?.itemId === port.itemId && last.edge === port.edge) {
      last.count += 1;
      last.perSecond += port.perSecond;
    } else {
      groups.push({ itemId: port.itemId, perSecond: port.perSecond, count: 1, edge: port.edge });
    }
  }
  return groups;
}
