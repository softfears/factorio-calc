import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import type { Compactness } from '../../types/plan';

/** Counts per recipe AND installed equipment, including copies of the blueprint. */
function productionInventory(blueprint: ExportedBlueprint) {
  const counts = new Map<string, number>();
  for (const machine of blueprint.content.machines) {
    const key = JSON.stringify([machine.machineId, machine.recipeId ?? machine.suggestedRecipeId ?? null, machine.setup ?? null]);
    counts.set(key, (counts.get(key) ?? 0) + machine.count * blueprint.copies);
  }
  return counts;
}

export function preservesProduction(original: ExportedBlueprint, retry: ExportedBlueprint) {
  const before = productionInventory(original);
  const after = productionInventory(retry);
  return retry.check.state === 'FINE' && retry.check.machines * retry.copies >= original.check.machines * original.copies &&
    [...before].every(([key, count]) => (after.get(key) ?? 0) >= count) &&
    retry.omissions.every((o) => original.omissions.some((old) => old.nodeId === o.nodeId && old.reason === o.reason && old.count >= o.count));
}

const plantBuildings: Record<string, readonly string[]> = {
  nuclear: ['nuclear-reactor', 'heat-exchanger', 'steam-turbine'],
  steam: ['boiler', 'steam-engine'],
  solar: ['solar-panel'],
  'heating-tower': ['heating-tower', 'heat-exchanger', 'steam-turbine'],
  'acid-steam': ['chemical-plant', 'steam-turbine'],
  'lightning-collector': ['lightning-collector'],
  'lightning-rod': ['lightning-rod'],
  fusion: ['fusion-reactor', 'fusion-generator'],
};

/** Use the actual building inventory, not the preview (which can be empty for large blueprints). */
export function requestedPowerError(factory: ExportedFactory, blueprint: ExportedBlueprint): Error | undefined {
  if (!factory.includePower) return;
  const source = factory.plan.power?.sourceId;
  const required = source && plantBuildings[source];
  if (!required) return new Error('Nie wybrano obsługiwanej elektrowni. Sprawdź ustawienia zasilania projektu.');
  const counts = new Set([
    ...blueprint.content.machines.filter(({ count }) => count > 0).map(({ machineId }) => machineId),
    ...blueprint.content.others.filter(({ count }) => count > 0).map(({ name }) => name),
  ]);
  const missing = required.filter((name) => !counts.has(name));
  if (missing.length > 0 || blueprint.omissions.some(({ reason }) => reason === 'POWER_PLANT')) {
    return new Error('Eksport nie zawiera kompletnej wybranej elektrowni. ' +
      (missing.length > 0 ? 'Brakuje: ' + missing.join(', ') + '. ' : '') +
      'Sprawdź wersję backendu i wygeneruj blueprint ponownie.');
  }
}

function checkRequestedPower(factory: ExportedFactory, blueprint: ExportedBlueprint) {
  const error = requestedPowerError(factory, blueprint);
  if (error) throw error;
}

/** Give a broken route one more attempt with different spacing, keeping the style and the production plan. */
export async function buildFactory(factory: ExportedFactory, signal: AbortSignal): Promise<ExportedBlueprint> {
  const { plan, style } = factory;
  const original = await blueprintApi.export(factory, signal);
  checkRequestedPower(factory, original);
  if (original.check.state !== 'FAULTY' || style === 'CITY_BLOCKS') return original;

  const current = plan.logistics.compactness ?? 'TIGHT';
  const compactness: Compactness = current === 'NORMAL' ? 'LOOSE' : 'NORMAL';
  const changed = { ...plan, logistics: { ...plan.logistics, compactness } };
  try {
    signal.throwIfAborted();
    const retry = await blueprintApi.export({ ...factory, plan: changed }, signal);
    checkRequestedPower(factory, retry);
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
