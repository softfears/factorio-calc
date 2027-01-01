import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import type { Smelting } from '../../types/plan';
import { busDirectionOf, moveFurnaces } from '../../utils/bus';
import { CENTRE_SIDES, centreSide, runsBackwards } from '../../utils/smeltingGroup';
import { buildFactory, preservesProduction } from './buildFactory';

const area = ({ content, copies }: ExportedBlueprint) => content.width * content.height * copies;

export interface FactoryExport {
  factory: ExportedFactory;
  blueprint: ExportedBlueprint;
  smeltingSearch?: { tried: number; skipped: number };
}

/** Split exports have to keep matching each other; city blocks already have their own smelting layout. */
export function canOptimizeSmelting(factory: ExportedFactory, hasSmelting: boolean): boolean {
  return hasSmelting && factory.part === 'ALL' && factory.style !== 'CITY_BLOCKS' && factory.plan.smelting !== 'SEPARATE' && smeltingCandidates(factory).length > 0;
}

/** Keep the chosen direction of material flow. In particular, do not turn a left-fed horizontal bus around. */
export function smeltingCandidates(factory: ExportedFactory): ExportedFactory[] {
  const { plan, style } = factory;
  const direction = style === 'MAIN_BUS' ? busDirectionOf(plan.logistics.busDirection) : undefined;
  const current = centreSide(plan.smelting, direction) ?? 'INCLUDED';
  const backwards = runsBackwards(plan.smelting, direction);
  const positions: Smelting[] = ['INCLUDED', ...CENTRE_SIDES.map(({ value }) => value)];
  return positions
    .filter((position) => position !== current && runsBackwards(position, direction) === backwards)
    .map((position) => ({ ...factory, plan: moveFurnaces(plan, position, direction) }));
}

/** One cancellable export, including the comparison. Never publish an intermediate candidate or mutate the saved plan. */
export async function exportFactory(factory: ExportedFactory, hasSmelting: boolean, signal: AbortSignal): Promise<FactoryExport> {
  signal.throwIfAborted();
  const original = await buildFactory(factory, signal);
  signal.throwIfAborted();
  let best: FactoryExport = { factory, blueprint: original };
  if (!canOptimizeSmelting(factory, hasSmelting)) return best;

  const candidates = smeltingCandidates(factory);
  let skipped = 0;
  for (const candidate of candidates) {
    signal.throwIfAborted();
    try {
      const blueprint = await buildFactory(candidate, signal);
      signal.throwIfAborted();
      if (!preservesProduction(original, blueprint) || blueprint.warnings.length > original.warnings.length) {
        skipped++;
      } else if (best.blueprint.check.state !== 'FINE' || area(blueprint) < area(best.blueprint)) {
        // A verified, usable layout wins over an unverified one. Otherwise compare
        // land including all copies, keeping the requested position on equal area.
        best = { factory: candidate, blueprint };
      }
    } catch {
      signal.throwIfAborted();
      skipped++;
    }
  }
  return { ...best, smeltingSearch: { tried: candidates.length + 1, skipped } };
}
