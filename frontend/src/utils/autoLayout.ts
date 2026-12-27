import type { FactoryLayout } from '../types/layout';
import { isBus } from './bus';
import { arrangeAlongBus } from './busLayout';
import { arrangeInLayers, type Size } from './layers';

/** Arranges the diagram: along the main bus if there is one, otherwise from raw materials to products. */
export function autoLayout(layout: FactoryLayout, sizeOf: (nodeId: string) => Size): FactoryLayout {
  return layout.nodes.some(isBus)
    ? arrangeAlongBus(layout, sizeOf)
    : { ...layout, nodes: arrangeInLayers(layout.nodes, layout.edges, sizeOf).nodes };
}
