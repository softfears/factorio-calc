import { describe, expect, it } from 'vitest';
import type { CalculationResult } from '../types/calculation';
import type { ProductionPlan } from '../types/plan';
import { GameIndex } from './gameIndex';
import { modulesOfMachine, neededModules, withinModuleLevel } from './moduleChoice';
import { emptyPlan } from './plan';
import { index } from './testData';

const step = (machineId: string, machinesBuilt: number, modules: [string, number][]) => ({
  machineId,
  machinesBuilt,
  setup: { modules: modules.map(([moduleId, count]) => ({ moduleId, count })) },
});
const result = {
  steps: [
    step('assembling-machine-2', 3, [['speed-module', 2]]),
    step('assembling-machine-2', 1, [['speed-module', 1], ['efficiency-module', 1]]),
    step('electric-mining-drill', 10, [['efficiency-module', 3]]),
    { machinesBuilt: 0 },
  ],
} as unknown as CalculationResult;

describe('modules chosen by the program', () => {
  it('counts them for every machine to place, the most needed first', () => {
    expect(neededModules(result)).toEqual([
      { moduleId: 'efficiency-module', count: 31 },
      { moduleId: 'speed-module', count: 7 },
    ]);
  });

  it('lists each kind once for a machine used on several steps', () => {
    expect(modulesOfMachine(result, 'assembling-machine-2')).toEqual(['speed-module', 'efficiency-module']);
    expect(modulesOfMachine(undefined, 'lab')).toEqual([]);
  });
});

describe('the level of modules that the player has', () => {
  const dataset = {
    ...index.dataset,
    modules: [
      ...index.dataset.modules,
      { id: 'speed-module-2', name: 'Speed module 2', category: 'speed', tier: 2, effects: { speed: 0.3 } },
      { id: 'speed-module-3', name: 'Speed module 3', category: 'speed', tier: 3, effects: { speed: 0.5 } },
    ],
  };
  const game = new GameIndex(dataset);
  const fast = [{ moduleId: 'speed-module-3', count: 2 }];
  const plan: ProductionPlan = {
    ...emptyPlan('test'),
    machineSetups: { lab: { modules: fast, beacons: [{ beaconId: 'beacon', count: 1, modules: fast }] }, 'electric-furnace': { qualityId: 'rare' } },
    recipeSetups: { 'iron-plate': { modules: [{ moduleId: 'speed-module', count: 1 }, { moduleId: 'speed-module-3', count: 1 }] } },
  };
  const at = (tier?: number) => withinModuleLevel({ ...plan, modules: { goal: 'AUTO', tier } }, game);

  it('lowers modules set earlier for laboratories, their beacons and single recipes', () => {
    const slow = [{ moduleId: 'speed-module', count: 2 }];
    expect(at(1).machineSetups).toEqual({ lab: { modules: slow, beacons: [{ beaconId: 'beacon', count: 1, modules: slow }] }, 'electric-furnace': { qualityId: 'rare' } });
    expect(at(1).recipeSetups).toEqual({ 'iron-plate': { modules: slow } });
    expect(at(2).machineSetups.lab?.modules).toEqual([{ moduleId: 'speed-module-2', count: 2 }]);
  });

  it('leaves everything as it is within the level or before one is chosen', () => {
    expect(at(3)).toEqual({ ...plan, modules: { goal: 'AUTO', tier: 3 } });
    expect(at().machineSetups).toEqual(plan.machineSetups);
    expect(withinModuleLevel(plan, game)).toBe(plan);
  });
});
