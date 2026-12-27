import type { FactoryLayout } from '../types/layout';
import { isBus } from './bus';
import { arrangeAlongBus } from './busLayout';
import { factoriesOf } from './factories';
import { arrangeInLayers, type Size } from './layers';

type SizeOf = (nodeId: string) => Size;

/** Leaves room for the frames and names of groups. */
const FACTORY_GAP = 160;

/** Arranges the diagram: along the main bus if there is one, otherwise from raw materials to products. */
function arrangeOne(layout: FactoryLayout, sizeOf: SizeOf): FactoryLayout {
  return layout.nodes.some(isBus)
    ? arrangeAlongBus(layout, sizeOf)
    : { ...layout, nodes: arrangeInLayers(layout.nodes, layout.edges, sizeOf).nodes };
}

/** Factories that were added separately or have their own main bus go one below another; loose elements share a place. */
export function autoLayout(layout: FactoryLayout, sizeOf: SizeOf): FactoryLayout {
  const factories = factoriesOf(layout);
  const separate = new Set(layout.nodes.filter((node) => isBus(node) || node.id.startsWith('part-')).map(({ id }) => factories.get(id)));
  const sectionOf = (id: string) => (separate.has(factories.get(id)) ? factories.get(id) : undefined);
  const sections = [...new Set(layout.nodes.map(({ id }) => sectionOf(id)))];
  if (sections.length < 2) return arrangeOne(layout, sizeOf);

  const placed = new Map<string, { x: number; y: number }>();
  let top = 0;
  for (const section of sections) {
    const nodes = layout.nodes.filter(({ id }) => sectionOf(id) === section);
    const edges = layout.edges.filter(({ source }) => sectionOf(source) === section);
    const arranged = arrangeOne({ nodes, edges }, sizeOf).nodes;
    const left = Math.min(...arranged.map(({ x }) => x));
    const highest = Math.min(...arranged.map(({ y }) => y));
    const lowest = Math.max(...arranged.map(({ id, y }) => y + sizeOf(id).height));
    arranged.forEach(({ id, x, y }) => placed.set(id, { x: x - left, y: y - highest + top }));
    top += lowest - highest + FACTORY_GAP;
  }
  return { ...layout, nodes: layout.nodes.map((node) => ({ ...node, ...placed.get(node.id) })) };
}
