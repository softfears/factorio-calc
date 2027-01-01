import { layoutApi } from '../../services/api';
import type { FactoryLayout, LayoutArrangement, LayoutChange } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { addGroup, PARTS_LINE, PARTS_STOCK } from '../../utils/groups';
import type { SchemeChoice } from './SchemeDialog';

/** What the dialog decides besides goals and power. */
export const equipmentOf = ({ smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, machineChoices, machineSetups, recipeSetups, modules, researchLevels, logistics, partsLineSide }: ProductionPlan) => ({
  smelting,
  flooringId,
  laboratoryPlace,
  laboratoryScheme,
  defence,
  robots,
  machineChoices,
  machineSetups,
  recipeSetups,
  modules,
  researchLevels,
  logistics,
  partsLineSide,
});

/** Legacy opt-out is read only for an existing drawing. A new drawing always uses the standard fuel cycle. */
export function standardFuelCycle(choice: SchemeChoice): SchemeChoice {
  const { power } = choice.plan;
  return power?.sourceId === 'nuclear' && power.kovarexEnrichment === false
    ? { ...choice, plan: { ...choice.plan, power: { ...power, kovarexEnrichment: undefined } } }
    : choice;
}

export interface Generated {
  drawn: FactoryLayout;
  /** Sections of the line. */
  line: { drawn: FactoryLayout; plan: ProductionPlan }[];
  conflicts: LayoutChange['conflicts'];
}

/** The plan rounds every stage up on its own, so the amounts are fitted to each other before the factory is shown. */
async function draw(plan: ProductionPlan, arrangement: LayoutArrangement, group?: string) {
  const raw = await layoutApi.generate(plan, arrangement);
  // A line of parts works by rules of its own, and its group tells them apart.
  const grouped = group ? addGroup(raw, raw.nodes.map(({ id }) => id), 'Części', group).layout : raw;
  const { layout, conflicts } = await layoutApi.optimize(plan, grouped);
  return { drawn: { ...layout, groups: raw.groups }, conflicts };
}

/** Draws the factory and its line of parts. A power plant that covers the factory gets the line's demand as well. */
export async function generate(choice: SchemeChoice): Promise<Generated> {
  const { plan: wanted, arrangement, isPartsBlock, line = [] } = standardFuelCycle(choice);
  const plan: ProductionPlan = isPartsBlock ? { ...wanted, smelting: 'INCLUDED' } : wanted;
  const { power } = plan;
  const sections = await Promise.all(line.map(async (section) => ({ ...(await draw(section, 'CHAIN', PARTS_LINE)), plan: section })));
  const demands = power?.coverFactory ? await Promise.all(sections.map((section) => layoutApi.analyze(section.plan, section.drawn))) : [];
  const extra = demands.reduce((sum, { peakElectricWatts }) => sum + peakElectricWatts, 0) / 1e6;
  const supplied = power ? { ...plan, power: { ...power, extraMegawatts: power.extraMegawatts + extra } } : plan;
  const { drawn, conflicts } = await draw(supplied, arrangement, isPartsBlock ? PARTS_STOCK : undefined);
  return { drawn, line: sections, conflicts: [...conflicts, ...sections.flatMap((section) => section.conflicts)] };
}
