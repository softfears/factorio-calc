import type { CalculationResult } from '../types/calculation';
import type { MachineSetup, ModuleGoal, ModuleSelection, ProductionPlan } from '../types/plan';
import { fromSlots, toSlots } from './equipment';
import type { GameIndex } from './gameIndex';

export const MODULE_GOALS: { id: ModuleGoal; name: string; text: string }[] = [
  {
    id: 'AUTO',
    name: 'Dobierz najlepsze',
    text: 'Każda maszyna dostaje to, co pomaga jej najbardziej: produktywność na końcu produkcji, prędkość tam, gdzie ubędzie maszyn, a oszczędność energii w koparkach i tam, gdzie maszyna ma zapas czasu.',
  },
  {
    id: 'FEWER_MACHINES',
    name: 'Prędkość',
    text: 'Najmniej maszyn i najmniejsza fabryka. Zwykle pobiera więcej prądu. Zielone moduły (wydajność) trafiają tylko tam, gdzie więcej prędkości nie zmniejszyłoby już liczby maszyn: oszczędzają prąd.',
  },
  {
    id: 'LESS_POWER',
    name: 'Wydajność (energia)',
    text: 'Najmniejszy pobór prądu, nawet o 80% w jednej maszynie. Liczba maszyn się nie zmienia.',
  },
  {
    id: 'FEWER_RESOURCES',
    name: 'Produktywność',
    text: 'Najmniej surowców na tę samą produkcję. Maszyny zwalniają i pobierają więcej prądu, więc zwykle jest ich więcej.',
  },
];

/**
 * The player cannot use better modules than those they have. Modules that were set earlier for a machine or a recipe,
 * those in beacons included, become the best ones of the same kind within the level.
 */
export function withinModuleLevel(plan: ProductionPlan, index: GameIndex): ProductionPlan {
  const level = plan.modules?.tier;
  if (level === undefined) return plan;
  const { modules: kinds } = index.dataset;
  const lowered = (moduleId: string) => {
    const module = index.modules.get(moduleId);
    if (!module || module.tier <= level) return moduleId;
    const owned = kinds.filter(({ category, tier }) => category === module.category && tier <= level);
    return owned.sort((a, b) => b.tier - a.tier)[0]?.id ?? moduleId;
  };
  const limit = (modules: ModuleSelection[]) => fromSlots(toSlots(modules).map((slot) => ({ ...slot, moduleId: lowered(slot.moduleId) })));
  const limitAll = (setups: Record<string, MachineSetup>) =>
    Object.fromEntries(
      Object.entries(setups).map(([id, setup]) => [
        id,
        {
          ...setup,
          ...(setup.modules && { modules: limit(setup.modules) }),
          ...(setup.beacons && { beacons: setup.beacons.map((beacon) => ({ ...beacon, modules: limit(beacon.modules) })) }),
        },
      ]),
    );
  return { ...plan, machineSetups: limitAll(plan.machineSetups), recipeSetups: limitAll(plan.recipeSetups) };
}

/** Modules of all machines together, as many as the player has to make. */
export function neededModules(result: CalculationResult): Pick<ModuleSelection, 'moduleId' | 'count'>[] {
  const counts = new Map<string, number>();
  for (const { setup, machinesBuilt } of result.steps) {
    for (const { moduleId, count } of setup?.modules ?? []) {
      counts.set(moduleId, (counts.get(moduleId) ?? 0) + count * machinesBuilt);
    }
  }
  return [...counts].map(([moduleId, count]) => ({ moduleId, count })).sort((a, b) => b.count - a.count);
}

/** Every kind of module that a machine has on some step, once each. */
export function modulesOfMachine(result: CalculationResult | undefined, machineId: string): string[] {
  const steps = result?.steps.filter((step) => step.machineId === machineId) ?? [];
  return [...new Set(steps.flatMap(({ setup }) => setup?.modules?.map(({ moduleId }) => moduleId) ?? []))];
}
