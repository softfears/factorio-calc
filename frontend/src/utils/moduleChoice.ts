import type { CalculationResult } from '../types/calculation';
import type { ModuleGoal, ModuleSelection } from '../types/plan';

export const MODULE_GOALS: { id: ModuleGoal; name: string; text: string }[] = [
  {
    id: 'AUTO',
    name: 'Dobierz najlepsze',
    text: 'Każda maszyna dostaje to, co pomaga jej najbardziej: produktywność na końcu produkcji, prędkość tam, gdzie ubędzie maszyn, a oszczędność energii w koparkach i tam, gdzie maszyna ma zapas czasu.',
  },
  {
    id: 'FEWER_MACHINES',
    name: 'Prędkość',
    text: 'Najmniej maszyn i najmniejsza fabryka. Pobiera więcej prądu.',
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
