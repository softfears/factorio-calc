import type { FactoryLayout } from './layout';
import type { ProductionPlan } from './plan';

/** A world uploaded for a review and what the backend found in it. Rates are per minute, as in the game's statistics. */

export type WorldStage = 'WAITING' | 'DOWNLOADING_GAME' | 'OPENING' | 'WATCHING' | 'DONE' | 'FAILED';

export interface WorldStatus {
  id: string;
  name: string;
  createdAt: string;
  stage: WorldStage;
  /** Part of the current stage, from 0 to 1, if known. */
  progress?: number;
  /** Why it failed. */
  problem?: string;
}

export interface Place {
  x: number;
  y: number;
}

export type Subject = 'SUPPLY' | 'POWER' | 'SCIENCE' | 'ORE' | 'ORDER';

export interface Mark {
  subject: Subject;
  value: number;
  weight: number;
}

export type FindingSeverity = 'CRITICAL' | 'WARNING' | 'INFO';

export type FindingKind =
  | 'NOT_PRODUCED'
  | 'TOO_FEW_MACHINES'
  | 'NOT_DELIVERED'
  | 'BY_PRODUCT_BLOCKED'
  | 'LOOP_EMPTY'
  | 'LOW_POWER'
  | 'GENERATORS_STARVED'
  | 'POWER_NEAR_LIMIT'
  | 'NO_POWER'
  | 'NO_FUEL'
  | 'NO_RECIPE'
  | 'NO_RESEARCH'
  | 'LABS_TOO_FAST'
  | 'ORE_DEPLETED'
  | 'ORE_RUNNING_OUT'
  | 'TRAINS_LOST'
  | 'BUILDING_FAULT'
  | 'EMPTY_MODULE_SLOTS'
  | 'EMPTY_BEACONS'
  | 'GHOSTS';

export interface BuildStep {
  /** Missing for a power plant. */
  recipeId?: string;
  machineId: string;
  count: number;
  perMinute: number;
}

export interface Finding {
  kind: FindingKind;
  severity: FindingSeverity;
  /** The most important first. */
  items: string[];
  recipeId?: string;
  buildingId?: string;
  /** State of the building in the words of the game. */
  status?: string;
  count?: number;
  /** Machines that stand still because of it, counted in whole machine time. */
  lost?: number;
  /** Units of the first item that are missing; for too fast laboratories, what they get. */
  perMinute?: number;
  stopsScience: boolean;
  /** Recipes that wait, those closest to the cause first. */
  affected: string[];
  steps: BuildStep[];
  /** Items that the factory already makes in excess. */
  spare: string[];
  /** Another way: replace this many of the present machines with faster ones. */
  upgrade?: { machineId: string; count: number };
  hoursLeft?: number;
  watts?: number;
  capacityWatts?: number;
  places: Place[];
}

export interface CountOf {
  id: string;
  count: number;
}

/** How machines spend their time. */
export type MachineState = 'working' | 'blocked' | 'starved' | 'noPower' | 'idle';

/** Machines doing the same work. The shares of time add up to 1. */
export interface ProductionGroup extends Record<MachineState, number> {
  recipeId?: string;
  machines: CountOf[];
  count: number;
  missing: { itemId: string; share: number }[];
  emptySlots: number;
}

export interface ItemFlow {
  itemId: string;
  made: number;
  used: number;
  capacity: number;
  demand: number;
  hourMade: number;
  hourUsed: number;
  shortage: number;
}

export interface WorldPower {
  usedWatts: number;
  capacityWatts: number;
  satisfaction: number;
  networks: number;
  sources: CountOf[];
  accumulatorJoules: number;
  chargeJoules: number;
}

export interface OreField {
  recipeId: string;
  drills: number;
  left: number;
  minedPerMinute: number;
  /** Missing for oil and for a field nobody mines at the moment. */
  hoursLeft?: number;
  yieldPercent?: number;
  place: Place;
}

export interface SurfaceReview {
  /** Number of the surface, also used by the map. */
  index: number;
  name: string;
  planetId?: string;
  platform: boolean;
  score?: number;
  marks: Mark[];
  findings: Finding[];
  groups: ProductionGroup[];
  items: ItemFlow[];
  power: WorldPower;
  ores: OreField[];
  researchPerMinute: number;
  machines: number;
  ghosts: number;
}

export interface WorldReview {
  datasetId: string;
  gameVersion: string;
  missingMods: string[];
  playedHours: number;
  watchedMinutes: number;
  score?: number;
  surfaces: SurfaceReview[];
  currentResearch?: string;
  researchProgress: number;
  trains: number;
}

export interface MapMachine {
  surface: number;
  name: string;
  recipeId?: string;
  x: number;
  y: number;
  width: number;
  height: number;
  /** What it does most of the time. */
  state: MachineState;
  working: number;
}

export interface WorldMap {
  names: { name: string; type: string }[];
  /** Surface, position in `names`, x, y, width, height and quarter turns of every building. */
  drawing: [number, number, number, number, number, number, number][];
  machines: MapMachine[];
}

export interface PlannedWorld {
  plan: ProductionPlan;
  /** Missing when only the settings were asked for. */
  layout?: FactoryLayout;
  warnings: string[];
}

/** What the factory of a world has that an extension can use. */
export interface BaseSummary {
  /** Packs that the base makes, or that the player has unlocked. */
  packs: { itemId: string; perMinute: number; isUnlocked: boolean }[];
  /** What machines with a full output would still make. */
  spare: { itemId: string; perMinute: number }[];
  laboratories: number;
  /** Packs of each kind that all laboratories can use up. */
  laboratoriesPerMinute: number;
  assemblerId?: string;
  /** False for worlds uploaded before blueprints were kept. */
  hasBlueprint: boolean;
  hasTerrain: boolean;
}

export interface BaseBlueprint {
  text: string;
  /** The same in squares; missing when it fits in one. */
  book?: string;
  /** Side of a square in tiles. */
  size: number;
  parts: { column: number; row: number }[];
  buildings: number;
  /** Circuit wires that lead from one square to another. */
  cutWires: number;
}

/** A new factory beside the base. Positions are tiles of the map. */
export interface Placement {
  blueprint: BaseBlueprint;
  x: number;
  y: number;
  width: number;
  height: number;
  isFree: boolean;
  isExplored: boolean;
}

export interface PlacementRequest {
  surface: number;
  name: string;
  text: string;
  withBase: boolean;
  flooringId?: string;
  /** Both missing for the nearest free place. */
  x?: number;
  y?: number;
}
