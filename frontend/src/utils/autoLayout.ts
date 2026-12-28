import type { FactoryLayout } from '../types/layout';
import type { BusSide } from '../types/plan';
import { isBus } from './bus';
import { arrangeAlongBus } from './busLayout';
import { factoriesOf } from './factories';
import { arrangeApart, type Size } from './layers';
import { separateSmelting } from './smeltingGroup';

type SizeOf = (nodeId: string) => Size;

/** Leaves room for the frames and names of groups. */
const FACTORY_GAP = 160;

/** Arranges the diagram: along the main bus if there is one, otherwise from raw materials to products. */
function arrangeOne(layout: FactoryLayout, sizeOf: SizeOf, busSide?: BusSide): FactoryLayout {
  if (layout.nodes.some(isBus)) return arrangeAlongBus(layout, sizeOf, busSide);
  const smelting = separateSmelting(layout);
  return { ...layout, nodes: arrangeApart(layout.nodes, layout.edges, sizeOf, (id) => smelting.has(id), 'RIGHT').nodes };
}

/** Factories that were added separately or have their own main bus go one below another; loose elements share a place. */
export function autoLayout(layout: FactoryLayout, sizeOf: SizeOf, busSide?: BusSide): FactoryLayout {
  const factories = factoriesOf(layout);
  const separate = new Set(layout.nodes.filter((node) => isBus(node) || node.id.startsWith('part-')).map(({ id }) => factories.get(id)));
  const sectionOf = (id: string) => (separate.has(factories.get(id)) ? factories.get(id) : undefined);
  const sections = [...new Set(layout.nodes.map(({ id }) => sectionOf(id)))];
  if (sections.length < 2) return arrangeOne(layout, sizeOf, busSide);

  const placed = new Map<string, { x: number; y: number }>();
  let top = 0;
  for (const section of sections) {
    const nodes = layout.nodes.filter(({ id }) => sectionOf(id) === section);
    const edges = layout.edges.filter(({ source }) => sectionOf(source) === section);
    const arranged = arrangeOne({ nodes, edges, groups: layout.groups }, sizeOf, busSide).nodes;
    const left = Math.min(...arranged.map(({ x }) => x));
    const highest = Math.min(...arranged.map(({ y }) => y));
    const lowest = Math.max(...arranged.map(({ id, y }) => y + sizeOf(id).height));
    arranged.forEach(({ id, x, y }) => placed.set(id, { x: x - left, y: y - highest + top }));
    top += lowest - highest + FACTORY_GAP;
  }
  return { ...layout, nodes: layout.nodes.map((node) => ({ ...node, ...placed.get(node.id) })) };
}
