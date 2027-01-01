import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { busDirectionOf } from '../../utils/bus';
import { PARTS_LINE } from '../../utils/groups';
import { runsBackwards } from '../../utils/smeltingGroup';
import { buildFactory } from './buildFactory';

export interface FactoryExport {
  factory: ExportedFactory;
  blueprint: ExportedBlueprint;
  layoutSearch?: NonNullable<ExportedBlueprint['layoutSearch']>;
}

export function canOptimizeLayout(factory: ExportedFactory): boolean {
  const parts = new Set(factory.layout.groups?.filter(({ id }) => id.startsWith(PARTS_LINE)).flatMap(({ nodeIds }) => nodeIds));
  const isPartsOnly = parts.size > 0 && factory.layout.nodes.every(({ id }) => parts.has(id));
  return !isPartsOnly && factory.part === 'ALL' && factory.style !== 'CITY_BLOCKS' && factory.plan.smelting !== 'SEPARATE';
}

/** The preference control is meaningful only if an alternative can keep the same material-flow direction. */
export function canOptimizeSmelting(factory: ExportedFactory, hasSmelting: boolean): boolean {
  const direction = factory.style === 'MAIN_BUS' ? busDirectionOf(factory.plan.logistics.busDirection) : undefined;
  return hasSmelting && canOptimizeLayout(factory) && !runsBackwards(factory.plan.smelting, direction);
}

/** One request compares candidates in the backend. Trials and repairs retain the settings which actually won. */
export async function exportFactory(factory: ExportedFactory, signal: AbortSignal): Promise<FactoryExport> {
  signal.throwIfAborted();
  const blueprint = await buildFactory({ ...factory, optimizeLayout: canOptimizeLayout(factory) }, signal);
  signal.throwIfAborted();
  const search = blueprint.layoutSearch;
  if (!search) return { factory, blueprint };
  const effective = { ...factory, plan: { ...factory.plan, smelting: search.smelting,
    logistics: { ...factory.plan.logistics, compactness: search.compactness } } };
  return { factory: effective, blueprint, layoutSearch: search };
}
