import type { FactoryLayout, LayoutAnalysis, LayoutChange } from '../types/layout';
import { reachesTarget } from './estimate';

export interface Change {
  before: number;
  after: number;
}

export interface StageChange extends Change {
  recipeId: string;
}

/** What one optimization did to the whole drawing, the good and the bad side by side. */
export interface OptimizationReport {
  added: StageChange[];
  removed: StageChange[];
  machines: Change;
  lines: Change;
  peakWatts: Change;
  /** Number of targets that are reached. */
  targets: Change & { total: number };
  conflicts: string[];
}

function machinesByRecipe({ nodes }: FactoryLayout): Map<string, number> {
  const counts = new Map<string, number>();
  for (const { recipeId, machineCount } of nodes) {
    if (recipeId && machineCount !== undefined) counts.set(recipeId, (counts.get(recipeId) ?? 0) + machineCount);
  }
  return counts;
}

const sum = (values: Iterable<number>) => [...values].reduce((total, value) => total + value, 0);

/** Parallel belts and pipes, both between elements and on a main bus. */
const lines = ({ nodes, edges }: FactoryLayout) => sum([...nodes, ...edges].map((element) => element.lines ?? 0));

const reached = ({ targets }: LayoutAnalysis) => targets.filter(reachesTarget).length;

/** Largest changes first. */
function stageChanges(before: FactoryLayout, after: FactoryLayout): StageChange[] {
  const [old, now] = [machinesByRecipe(before), machinesByRecipe(after)];
  return [...new Set([...old.keys(), ...now.keys()])]
    .map((recipeId) => ({ recipeId, before: old.get(recipeId) ?? 0, after: now.get(recipeId) ?? 0 }))
    .filter((stage) => stage.before !== stage.after)
    .sort((a, b) => Math.abs(b.after - b.before) - Math.abs(a.after - a.before));
}

export function optimizationReport(
  before: { layout: FactoryLayout; analysis: LayoutAnalysis },
  after: { layout: FactoryLayout; analysis: LayoutAnalysis },
  conflicts: LayoutChange['conflicts'],
): OptimizationReport {
  const stages = stageChanges(before.layout, after.layout);
  const compare = <T>(measure: (side: { layout: FactoryLayout; analysis: LayoutAnalysis }) => T) => ({ before: measure(before), after: measure(after) });
  return {
    added: stages.filter((stage) => stage.after > stage.before),
    removed: stages.filter((stage) => stage.after < stage.before),
    machines: compare(({ layout }) => sum(machinesByRecipe(layout).values())),
    lines: compare(({ layout }) => lines(layout)),
    peakWatts: compare(({ analysis }) => analysis.peakElectricWatts),
    targets: { ...compare(({ analysis }) => reached(analysis)), total: after.analysis.targets.length },
    conflicts: conflicts.map(({ message }) => message),
  };
}
