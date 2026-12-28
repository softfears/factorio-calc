import { describe, expect, it } from 'vitest';
import type { CalculationResult } from '../types/calculation';
import { modulesOfMachine, neededModules } from './moduleChoice';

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
