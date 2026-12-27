/** What the user decides. Sent to the backend, which does all the calculations. */

export type RateUnit = 'PER_SECOND' | 'PER_MINUTE';

export interface ProductionTarget {
  itemId: string;
  amount: number;
  unit: RateUnit;
}

export interface ModuleSelection {
  moduleId: string;
  qualityId?: string;
  count: number;
}

export interface BeaconSelection {
  beaconId: string;
  qualityId?: string;
  count: number;
  sharedBy?: number;
  modules: ModuleSelection[];
}

/** Missing `modules` or `beacons` mean "take the defaults", an empty list means "none". */
export interface MachineSetup {
  machineId?: string;
  qualityId?: string;
  modules?: ModuleSelection[];
  beacons?: BeaconSelection[];
}

export interface LogisticsSettings {
  beltId?: string;
  beltStackSize?: number;
  inserterId?: string;
  inserterCapacityLevel?: number;
}

export interface ProductionPlan {
  datasetId: string;
  targets: ProductionTarget[];
  recipeChoices: Record<string, string>;
  importedItems: string[];
  /** `undefined` means the dataset's list. */
  conversionRecipes?: string[];
  machineChoices: Record<string, string>;
  machineSetups: Record<string, MachineSetup>;
  recipeSetups: Record<string, MachineSetup>;
  fuelChoices: Record<string, string>;
  includeFuel: boolean;
  researchLevels: Record<string, number>;
  resourceYieldPercent: number;
  logistics: LogisticsSettings;
}
