/** What the user decides. Sent to the backend, which does all the calculations. */

export type RateUnit = 'PER_SECOND' | 'PER_MINUTE';

export interface ProductionTarget {
  itemId: string;
  amount: number;
  unit: RateUnit;
  /** How many an exported factory keeps in a chest before it stops; without it a belt takes the product away. */
  stock?: number;
  /** Its machines get enough to work without a break; the amount is then only the least one. */
  nonstop?: boolean;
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

/** Where production blocks stand, seen on the game's map with the main bus running down. */
export type BusSide = 'LEFT' | 'RIGHT' | 'BOTH';

/** Which way the main bus runs on the map: from top to bottom or from left to right. */
export type BusDirection = 'VERTICAL' | 'HORIZONTAL';

/** How tightly production blocks are packed around the main bus. */
export type Compactness = 'LOOSE' | 'NORMAL' | 'TIGHT' | 'TIGHTEST';

/** How the machines for science packs stand below the main bus. */
export type PackBlockStyle = 'PUZZLE' | 'STACK' | 'GRID' | 'LINE' | 'FACTORIES';

export interface LogisticsSettings {
  beltId?: string;
  beltStackSize?: number;
  inserterId?: string;
  /** The fastest one that an exported factory may use; any when missing. Does not change any amounts. */
  bestInserterId?: string;
  inserterCapacityLevel?: number;
  /** `BOTH` when missing. Does not change any amounts. */
  busSide?: BusSide;
  busDirection?: BusDirection;
  /** `TIGHT` when missing. Does not change any amounts. */
  compactness?: Compactness;
  /** `PUZZLE` when missing. Does not change any amounts. */
  packBlockStyle?: PackBlockStyle;
  /** The factory is exported as city blocks. Does not change any amounts. */
  cityBlocks?: boolean;
  /** Side of a block in tiles; the program chooses when missing. */
  cityBlockSize?: CityBlockSize;
}

export type CityBlockSize = 96 | 128 | 160;

/** The factory's own power plant. */
export interface PowerSettings {
  sourceId: string;
  /** Fuel of boilers and heating towers; the usual one of the planet when missing. */
  fuelItemId?: string;
  /** Follows the demand of the factory, the plant's own machines included. */
  coverFactory: boolean;
  /** Power on top of that, or all of it for a separate power plant. */
  extraMegawatts: number;
  /** Reactors stand side by side for the neighbour bonus. */
  groupedReactors: boolean;
  /** Legacy saved choice; new nuclear plants use automatic enrichment where supported. */
  kovarexEnrichment?: boolean | null;
}

/** Furnaces at the head of the factory, or as a part and a blueprint of their own. */
/** A centre has all furnaces beside the factory. Its side is seen with the main bus running down. */
/** `CENTRE_LEFT` and `CENTRE_RIGHT` come only from older projects: seen along the main bus, not on the map. */
export type Smelting = 'INCLUDED' | 'SEPARATE' | 'CENTRE_WEST' | 'CENTRE_EAST' | 'CENTRE_NORTH' | 'CENTRE_SOUTH' | 'CENTRE_LEFT' | 'CENTRE_RIGHT';

export type LaboratorySide = 'LEFT' | 'RIGHT' | 'TOP' | 'BOTTOM';

/** Where the laboratories of an exported factory stand: on one side of it or, with both numbers, where the user has moved them. */
export interface LaboratoryPlace {
  side?: LaboratorySide;
  /** Tiles from the upper left corner of the factory without them. */
  x?: number;
  y?: number;
}

/** How the laboratories of an exported factory are arranged; the last three add beacons. */
export type LaboratoryScheme = 'DIRECT' | 'PAIRS' | 'CHAINS' | 'SHARED_BEACONS' | 'BEACON_ROWS' | 'BEACON_RING';

export type DefenceStrength = 'LIGHT' | 'NORMAL' | 'HEAVY';

/** Turrets, mines and walls around an exported factory. */
export interface DefenceSettings {
  buildingIds: string[];
  /** How close together they stand; `NORMAL` when missing. */
  strength?: DefenceStrength;
  /** Free tiles between the factory and the defence. */
  margin?: number;
}

/** Flying robots of an exported factory. Each choice does what the ones before it do. */
export type RobotNetwork = 'NONE' | 'REPAIR' | 'TRANSPORT' | 'WORKSHOP';

/** What the modules chosen by the program are for. */
export type ModuleGoal = 'AUTO' | 'FEWER_MACHINES' | 'LESS_POWER' | 'FEWER_RESOURCES';

export interface ModuleStrategy {
  goal: ModuleGoal;
  /** The best modules that the player has, the first ones when missing. */
  tier?: number;
}

/** What an exported factory gets beyond its plan after a repair: shares, so 0.2 means 20% more. */
export interface Reinforcement {
  /** By recipe id. */
  machines: Record<string, number>;
  /** By item id. */
  belts: Record<string, number>;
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
  /** Where the factory stands; without it the recipes of all planets are mixed. */
  planetId?: string;
  /** `undefined` means that power comes from outside. */
  power?: PowerSettings;
  /** `INCLUDED` when missing. Does not change any amounts. */
  smelting?: Smelting;
  /** What covers the ground under the exported factory; bare when missing. */
  flooringId?: string;
  /** Below the factory when missing. */
  laboratoryPlace?: LaboratoryPlace;
  /** `DIRECT` when missing. */
  laboratoryScheme?: LaboratoryScheme;
  /** Nothing is built around the exported factory when missing. */
  defence?: DefenceSettings;
  /** `NONE` when missing. */
  robots?: RobotNetwork;
  /** Fills the slots about which the player has not decided; they stay empty when missing. */
  modules?: ModuleStrategy;
  /** Side of the exported factory with a separate line of building parts; the left or the right one when missing. */
  partsLineSide?: LaboratorySide;
  /** Nothing when missing. */
  reinforcement?: Reinforcement;
}
