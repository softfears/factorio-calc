import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import type { Compactness } from '../../types/plan';

export function preservesProduction(original: ExportedBlueprint, retry: ExportedBlueprint) {
  return retry.check.state === 'FINE' && retry.check.machines * retry.copies >= original.check.machines * original.copies &&
    retry.omissions.every((o) => original.omissions.some((old) => old.nodeId === o.nodeId && old.reason === o.reason && old.count >= o.count));
}

/** Give a broken route one more attempt with different spacing, keeping the style and the production plan. */
export async function buildFactory(factory: ExportedFactory, signal: AbortSignal): Promise<ExportedBlueprint> {
  const { plan, layout, name, poles, part, style } = factory;
  const choices = { poles, part, style };
  const original = await blueprintApi.export(plan, layout, name, choices, signal);
  if (original.check.state !== 'FAULTY' || style === 'CITY_BLOCKS') return original;

  const current = plan.logistics.compactness ?? 'TIGHT';
  const compactness: Compactness = current === 'NORMAL' ? 'LOOSE' : 'NORMAL';
  const changed = { ...plan, logistics: { ...plan.logistics, compactness } };
  try {
    signal.throwIfAborted();
    const retry = await blueprintApi.export(changed, layout, name, choices, signal);
    if (!preservesProduction(original, retry)) return original;
    return {
      ...retry,
      warnings: [
        ...retry.warnings,
        'Pierwszy układ miał błędy połączeń. Zmieniłem odstępy na potrzeby eksportu i ponownie sprawdziłem połączenia. Ustawienia projektu pozostały bez zmian.',
      ],
    };
  } catch {
    // Preserve the original diagnostics and the repair controls even if the second layout does not fit.
    signal.throwIfAborted();
    return original;
  }
}
