import type { Beacon, Effect, GameModule, Machine, Recipe } from '../types/gameData';
import type { ModuleSelection } from '../types/plan';

function allowsBenefits(module: GameModule, allowed: Effect[] | undefined): boolean {
  return Object.entries(module.effects).every(([effect, value]) => {
    const beneficial = effect === 'consumption' ? value < 0 : value > 0;
    return !beneficial || (allowed ?? []).includes(effect as Effect);
  });
}

/** Modules worth offering for a machine. The backend checks the final choice. */
export function modulesForMachine(modules: GameModule[], machine: Machine, recipe?: Recipe): GameModule[] {
  return modules.filter(
    (module) =>
      allowsBenefits(module, machine.allowedEffects) && (!recipe || allowsBenefits(module, recipe.allowedEffects)),
  );
}

export function modulesForBeacon(modules: GameModule[], beacon: Beacon): GameModule[] {
  return modules.filter((module) => allowsBenefits(module, beacon.allowedEffects));
}

/** One entry for each occupied slot. */
export function toSlots(selections: ModuleSelection[]): Omit<ModuleSelection, 'count'>[] {
  return selections.flatMap(({ moduleId, qualityId, count }) =>
    Array.from({ length: count }, () => ({ moduleId, qualityId })),
  );
}

export function fromSlots(slots: Omit<ModuleSelection, 'count'>[]): ModuleSelection[] {
  const selections: ModuleSelection[] = [];
  for (const { moduleId, qualityId } of slots) {
    const same = selections.find((entry) => entry.moduleId === moduleId && entry.qualityId === qualityId);
    if (same) same.count += 1;
    else selections.push(qualityId ? { moduleId, qualityId, count: 1 } : { moduleId, count: 1 });
  }
  return selections;
}
