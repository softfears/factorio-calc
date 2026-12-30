/** Shapes of the dataset endpoint (`GET /api/v1/datasets/{id}`). */

/** One unit of `ENERGY` is 1 MJ, so its rate per second is a power in MW. One of `RESEARCH` is one unit of a technology. */
export type ItemType = 'ITEM' | 'FLUID' | 'ENERGY' | 'RESEARCH';
export type RecipeKind =
  | 'CRAFTING'
  | 'RECYCLING'
  | 'MINING'
  | 'PUMPING'
  | 'BOILING'
  | 'BURNING'
  | 'HEATING'
  | 'GENERATING'
  | 'SOLAR'
  | 'LIGHTNING'
  | 'GROWING'
  | 'SPOILING'
  | 'ROCKET_LAUNCH'
  | 'RESEARCH';
export type Effect = 'speed' | 'productivity' | 'consumption' | 'quality';

/** Position of an icon in the dataset's sprite sheet. */
export interface IconPosition {
  x: number;
  y: number;
}

export interface DatasetSource {
  name: string;
  url: string;
  mods: Record<string, string>;
  notes?: string;
}

export interface DatasetSummary {
  id: string;
  name: string;
  gameVersion: string;
  variant: 'VANILLA' | 'SPACE_AGE';
  source: DatasetSource;
  items: number;
  recipes: number;
  machines: number;
}

export interface Item {
  id: string;
  name: string;
  type: ItemType;
  group: string;
  stackSize?: number;
  fuel?: { categories: string[]; energyJoules: number; burntResult?: string };
  spoilSeconds?: number;
  icon?: IconPosition;
}

export interface Ingredient {
  item: string;
  amount: number;
  minimumTemperature?: number;
}

export interface Product {
  item: string;
  amount: number;
  probability?: number;
  catalyst?: number;
  temperature?: number;
}

export interface Recipe {
  id: string;
  name: string;
  kind: RecipeKind;
  categories: string[];
  seconds: number;
  ingredients: Ingredient[];
  products: Product[];
  icon?: IconPosition;
  allowedEffects?: Effect[];
  maximumProductivity?: number;
  surfaces?: string[];
  machineless?: boolean;
  depletingYield?: boolean;
  /** Machine whose neighbours of the same kind raise the output, as with nuclear reactors. */
  neighbourBonusFrom?: string;
  /** Of a technology. */
  research?: {
    /** Of its first level. */
    units: number;
    endless?: boolean;
    /** Science packs that it makes available. */
    unlocks?: string[];
  };
}

export interface Machine {
  id: string;
  name: string;
  kind: string;
  speed: number;
  categories: string[];
  energy: {
    type: 'ELECTRIC' | 'BURNER' | 'HEAT' | 'NONE';
    activeWatts?: number;
    drainWatts?: number;
    fuelCategories?: string[];
    effectivity?: number;
  };
  moduleSlots?: number;
  allowedEffects?: Effect[];
  acceptsBeacons?: boolean;
  baseProductivity?: number;
  /** Part of the ingredients that it really uses up. */
  ingredientShare?: number;
  maximumIngredients?: number;
  /** Places where the machine can stand; everywhere when missing. */
  surfaces?: string[];
  size: [number, number];
  icon?: IconPosition;
}

export interface GameModule {
  id: string;
  name: string;
  category: string;
  tier: number;
  effects: Partial<Record<Effect, number>>;
  icon?: IconPosition;
}

export interface Beacon {
  id: string;
  name: string;
  moduleSlots: number;
  effectivity: number;
  powerWatts: number;
  allowedEffects: Effect[];
  icon?: IconPosition;
}

export interface Belt {
  id: string;
  name: string;
  itemsPerSecond: number;
  undergroundId?: string;
  /** Tiles from the entrance to the farthest exit. */
  undergroundDistance?: number;
  splitterId?: string;
  icon?: IconPosition;
}

export interface Inserter {
  id: string;
  name: string;
  cycleTicks: number;
  bulk?: boolean;
  /** Things that it holds beyond what research allows. */
  stackSizeBonus?: number;
  icon?: IconPosition;
}

export interface Quality {
  id: string;
  name: string;
  level: number;
  multiplier: number;
  color: string;
}

export interface ElectricPole {
  id: string;
  name: string;
  /** Side in tiles. */
  size: number;
  /** Reach of the powered square from the centre, in tiles. */
  supplyDistance: number;
  /** Longest wire to another pole of the same kind. */
  wireReach?: number;
  icon?: IconPosition;
}

/** The building in which flying robots live. Distances go from its centre to the edges of the squares that it covers. */
export interface Roboport {
  id: string;
  size: number;
  logisticDistance: number;
  constructionDistance: number;
  idleWatts: number;
  maximumWatts: number;
  robotCapacity: number;
  /** Chest that robots take spare parts from. */
  storeId: string;
}

/** An item laid on the ground on which the player walks faster. */
export interface Flooring {
  id: string;
  name: string;
  /** Multiplier compared to plain ground. */
  walkingSpeed: number;
  icon?: IconPosition;
}

/** A building that protects a factory. */
export interface Defence {
  id: string;
  name: string;
  kind: 'TURRET' | 'MINE' | 'WALL';
  /** Tiles; missing for walls. */
  range?: number;
  /** The simplest ammunition that fits. */
  ammoId?: string;
  /** Fires this fluid. */
  fluidId?: string;
  electric?: boolean;
  /** Power while it waits for enemies. */
  drainWatts?: number;
  /** Its shots go through the player's own walls. */
  friendlyFire?: boolean;
  icon?: IconPosition;
}

export interface ProductivityResearch {
  id: string;
  name: string;
  recipes?: Record<string, number>;
  miningPerLevel?: number;
  /** For every technology. */
  researchPerLevel?: number;
}

/** Makes laboratories faster. */
export interface LabResearch {
  id: string;
  name: string;
  /** Total bonus after each level, from the first. */
  speedByLevel: number[];
}

/** A way of making electricity: the recipes of everything from electricity down to its fuel. */
export interface PowerSource {
  id: string;
  name: string;
  description: string;
  recipes: Record<string, string>;
  /** Set when the user can choose the fuel. */
  fuelCategory?: string;
  /** Machine that gains from standing next to others of its kind. */
  reactor?: string;
}

/** A place where a factory can stand. */
export interface Planet {
  id: string;
  name: string;
  description: string;
  surface: string;
  icon?: IconPosition;
  solarPercent: number;
  daySeconds: number;
  /** Collected there without a recipe. */
  resources: string[];
  /** Recipes other than the default ones, by item. */
  recipes: Record<string, string>;
  /** Items that could be made there only out of deliveries, so they are delivered themselves. */
  imports: string[];
  /** Fuels other than the default ones, by fuel category. */
  fuels: Record<string, string>;
  /** Power sources that work there, the most sensible one first. */
  powerSources: string[];
  /** Nests send attacks; demolishers guard their territories. Missing where nothing attacks. */
  enemies?: 'NESTS' | 'TERRITORIES';
}

export interface GameDataset {
  id: string;
  name: string;
  gameVersion: string;
  variant: 'VANILLA' | 'SPACE_AGE';
  source: DatasetSource;
  items: Item[];
  recipes: Recipe[];
  machines: Machine[];
  modules: GameModule[];
  beacons: Beacon[];
  belts: Belt[];
  inserters: Inserter[];
  inserterCapacityLevels: { level: number; hand: number; bulkHand: number }[];
  maximumBeltStackSize: number;
  pipeline: { perSecond: number; description: string; source: string };
  electricPoles: ElectricPole[];
  floorings: Flooring[];
  /** Missing in datasets that describe none; factories then have no robots. */
  roboport?: Roboport;
  defences: Defence[];
  qualities: Quality[];
  productivityResearch: ProductivityResearch[];
  labResearch?: LabResearch;
  accumulator?: { id: string; capacityJoules: number; maximumWatts: number };
  powerSources: PowerSource[];
  planets: Planet[];
  defaults: {
    recipes: Record<string, string>;
    conversionRecipes: string[];
    machines: Record<string, string>;
    fuels: Record<string, string>;
  };
}
