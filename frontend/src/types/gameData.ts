/** Shapes of the dataset endpoint (`GET /api/v1/datasets/{id}`). */

export type ItemType = 'ITEM' | 'FLUID';
export type RecipeKind =
  | 'CRAFTING'
  | 'RECYCLING'
  | 'MINING'
  | 'PUMPING'
  | 'BOILING'
  | 'BURNING'
  | 'GROWING'
  | 'SPOILING'
  | 'ROCKET_LAUNCH';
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
}

export interface Product extends Ingredient {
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
  maximumIngredients?: number;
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
  icon?: IconPosition;
}

export interface Inserter {
  id: string;
  name: string;
  cycleTicks: number;
  bulk?: boolean;
  icon?: IconPosition;
}

export interface Quality {
  id: string;
  name: string;
  level: number;
  multiplier: number;
  color: string;
}

export interface ProductivityResearch {
  id: string;
  name: string;
  recipes?: Record<string, number>;
  miningPerLevel?: number;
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
  qualities: Quality[];
  productivityResearch: ProductivityResearch[];
  defaults: {
    recipes: Record<string, string>;
    conversionRecipes: string[];
    machines: Record<string, string>;
    fuels: Record<string, string>;
  };
}
