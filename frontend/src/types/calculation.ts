import type { RecipeKind } from './gameData';
import type { MachineSetup } from './plan';

/** Answer of `POST /api/v1/calculations`. Rates are per second, power is in watts. */

export interface Amount {
  itemId: string;
  perSecond: number;
}

export interface Step {
  recipeId: string;
  kind: RecipeKind;
  machineId?: string;
  setup?: MachineSetup;
  craftsPerSecond: number;
  machinesRequired: number;
  machinesBuilt: number;
  utilization: number;
  speed: number;
  speedBonus: number;
  productivity: number;
  consumptionMultiplier: number;
  qualityChance: number;
  inputs: Amount[];
  outputs: Amount[];
  fuel?: Amount;
  /** Machines alone; inserters have their own figures. */
  power: {
    averageElectricWatts: number;
    peakElectricWatts: number;
    averageInserterWatts: number;
    peakInserterWatts: number;
    fuelWatts: number;
    heatWatts: number;
  };
  beaconsBuilt: number;
  inserters?: { inputPerMachine: number; outputPerMachine: number; total: number };
  itemsInProcess: number;
}

export interface ItemTransport {
  kind: 'BELT' | 'PIPE' | 'WIRE';
  beltId?: string;
  unitCapacity: number;
  required: number;
  built: number;
}

export interface ItemBalance {
  itemId: string;
  produced: number;
  consumed: number;
  imported: number;
  demanded: number;
  surplus: number;
  raw: boolean;
  transport: ItemTransport;
}

export interface Flow {
  sourceRecipeId?: string;
  targetRecipeId?: string;
  itemId: string;
  perSecond: number;
  role: 'INGREDIENT' | 'FUEL' | 'TARGET' | 'SURPLUS';
}

export interface MachineSummary {
  machineId: string;
  required: number;
  built: number;
  averageElectricWatts: number;
  peakElectricWatts: number;
  fuelWatts: number;
}

export type Severity = 'INFO' | 'WARNING' | 'CRITICAL';

export interface Bottleneck {
  type: 'BELT' | 'PIPE' | 'INSERTER' | 'MACHINE' | 'SUPPLY' | 'BLOCKED_OUTPUT';
  severity: Severity;
  elementId: string;
  load: number;
  message: string;
}

export interface CalculationResult {
  datasetId: string;
  steps: Step[];
  items: ItemBalance[];
  flows: Flow[];
  machines: MachineSummary[];
  power: {
    averageElectricWatts: number;
    peakElectricWatts: number;
    /** Part of the peak taken by inserters. */
    inserterWatts: number;
    beaconWatts: number;
    fuelWatts: number;
    heatWatts: number;
  };
  powerPlant?: { sourceId: string; demandWatts: number; capacityWatts: number; accumulators: number };
  bottlenecks: Bottleneck[];
  cycles: { recipeIds: string[]; itemIds: string[]; sustainable: boolean; importedItem?: string }[];
  notices: { code: string; message: string }[];
}
