import type { FactoryLayout } from './layout';
import type { Compactness, MachineSetup, ProductionPlan, Smelting } from './plan';

/** Blueprints copied from the game (`/api/v1/blueprints`). */

export interface MachineGroup {
  id: string;
  machineId: string;
  /** Missing when the blueprint does not say, as with furnaces and drills. */
  recipeId?: string;
  /** Worked out from the machines that a furnace supplies. */
  suggestedRecipeId?: string;
  count: number;
  setup: MachineSetup;
}

export interface DrawnEntity {
  name: string;
  x: number;
  y: number;
  width: number;
  height: number;
  /** Quarter turns clockwise from north. */
  turns: number;
  groupId?: string;
  /** Direction of a piece of railway in sixteenths of a turn. */
  track?: number;
}

export interface BlueprintContent {
  index: number;
  label?: string;
  /** Names of the books around the blueprint. */
  book: string[];
  width: number;
  height: number;
  machines: MachineGroup[];
  beltId?: string;
  others: { name: string; count: number }[];
  /** Empty when there is too much to draw. */
  drawing: DrawnEntity[];
  warnings: string[];
}

/** Without ids: medium poles of normal quality. */
export interface PoleChoice {
  poleId?: string;
  qualityId?: string;
}

export interface PlacedBlueprint {
  layout: FactoryLayout;
  warnings: string[];
}

export type Edge = 'NORTH' | 'EAST' | 'SOUTH' | 'WEST';

/** Where the player connects a belt or a pipe to an exported factory. */
export interface BlueprintPort {
  itemId: string;
  isInput: boolean;
  perSecond: number;
  /** Tile, counted from the corner of the drawing. */
  x: number;
  y: number;
  /** Side of the blueprint on which it continues. */
  edge: Edge;
}

/** Rectangle of tiles, counted from the corner of the drawing. */
export interface Area {
  x: number;
  y: number;
  width: number;
  height: number;
}

/** Laboratories with their inserters and belts, which move as one, and the factory without them. */
export interface LaboratoryBlock {
  laboratories: Area;
  factory: Area;
}

/** Robots that repair and rebuild the factory, and what to give them. */
export interface RobotService {
  roboports: Area[];
  /** Chests for spare parts. */
  store: Area[];
  constructionRobots: number;
  logisticRobots: number;
  spareParts: { itemId: string; qualityId?: string; count: number }[];
  /** Part of the factory's area in which robots repair and build. */
  constructionShare: number;
  /** Part of the area in which they carry items. */
  logisticShare: number;
  /** What the network gets from the factory itself; missing when nothing does. */
  supplies?: {
    /** Items that chests beside machines and belts keep ready for the robots. */
    offers: string[];
    /** Spare parts of which the network keeps this many without the player. */
    made: { itemId: string; count: number }[];
    /** Missing when the factory lacks everything for it. */
    workshop?: Area;
  };
}

/** Why the player has to place machines by hand. */
export type OmissionReason = 'NEEDS_PLACE' | 'POWER_PLANT' | 'NEEDS_SORTING' | 'ROCKET' | 'TOO_MANY_ITEMS';

export interface OmittedMachines {
  nodeId: string;
  machineId: string;
  recipeId: string;
  count: number;
  reason: OmissionReason;
}

/** Furnaces can be left out of a blueprint or get one of their own. */
export type FactoryPart = 'ALL' | 'WITHOUT_SMELTING' | 'SMELTING';

/**
 * `COMPACT` packs all machines together, `MAIN_BUS` puts production areas beside long parallel belts, and `CITY_BLOCKS`
 * connects square blocks with trains.
 */
export type FactoryStyle = 'COMPACT' | 'MAIN_BUS' | 'CITY_BLOCKS';

/** Where the player puts ammunition for turrets. */
export interface AmmoSupply {
  itemId: string;
  chests: number;
  /** How much of it fills the belt; zero when every turret has its own chest. */
  onBelt: number;
  /** How much of it robots keep in every chest; zero when the player fills them. */
  order: number;
}

export interface BuiltDefence {
  /** Number of every building that it takes. */
  items: Record<string, number>;
  ammo: AmmoSupply[];
  /** Power while there are no enemies. */
  idleWatts: number;
}

/** Squares of one grid on the map, pasted one by one. The game builds only on land that the player sees. */
export interface BlueprintBook {
  text: string;
  /** Side of a square in tiles. */
  size: number;
  /** Where the squares lie, counted from 0, in the order of their numbers. Those without buildings are missing. */
  parts: { column: number; row: number }[];
}

/** A place that can never work, however long the factory runs. */
export interface ConnectionFault {
  kind: 'LACKS_INGREDIENTS' | 'GETS_NOTHING' | 'GETS_A_MIXTURE' | 'BLOCKS_THE_BELT' | 'WRONG_CARGO' | 'PIPE_TOO_LONG';
  recipeId?: string;
  /** Missing when it is about a belt or a pipe. */
  machineId?: string;
  /** What never arrives, or for a belt first the item that blocks and then those that wait behind it. */
  items: string[];
  x: number;
  y: number;
}

/** Whether everything gets where it is needed, worked out without playing. */
export interface ConnectionCheck {
  state: 'FINE' | 'FAULTY' | 'UNKNOWN';
  machines: number;
  /** The first of them. */
  faults: ConnectionFault[];
  faultCount: number;
  emptyBeacons: number;
  diagnostic?: string | null;
}

export interface ExportedBlueprint {
  /** What the player pastes into the game. */
  text: string;
  /** The same factory cut into squares; missing when it fits in one. */
  book?: BlueprintBook;
  content: BlueprintContent;
  ports: BlueprintPort[];
  omissions: OmittedMachines[];
  warnings: string[];
  /** How many times to paste it: a very large factory is several equal ones. */
  copies: number;
  /** Items under the whole factory; missing when the ground stays bare. */
  flooring?: { itemId: string; count: number };
  /** Missing when nothing protects the factory. */
  defence?: BuiltDefence;
  /** Missing when the blueprint has none. */
  laboratories?: LaboratoryBlock;
  /** Missing when the blueprint has none. */
  robots?: RobotService;
  /** Chests in which finished products wait, each with room for `count` items. */
  stocks: { itemId: string; count: number; x: number; y: number }[];
  check: ConnectionCheck;
  /** Actual settings selected by the backend for this export, not saved project settings. */
  layoutSearch?: { smelting: Smelting; compactness: Compactness; tried: number; skipped: number } | null;
}

/** A factory with all the choices that decide how its blueprint is laid out. */
export interface ExportedFactory {
  plan: ProductionPlan;
  layout: FactoryLayout;
  name: string;
  poles: PoleChoice;
  part: FactoryPart;
  style: FactoryStyle;
  includePower: boolean;
  /** Requested only for an ordinary export; trials/repairs keep the effective layout. */
  optimizeLayout?: boolean;
}
