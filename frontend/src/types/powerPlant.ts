import type { ExportedBlueprint, PoleChoice } from './blueprint';

/** Power plants to paste into the game (`/api/v1/power-plants`) and what a world needs (`/api/v1/worlds/{id}/power`). */

export interface PowerNeed {
  datasetId: string;
  /** The world was read by an older version, which did not count all buildings. */
  isEstimated: boolean;
  places: PlaceNeed[];
}

/** One planet or platform. Power is in watts. */
export interface PlaceNeed {
  index: number;
  name: string;
  planetId?: string;
  platform: boolean;
  /** Average while the factory was watched. */
  usedWatts: number;
  /** The busiest moment of the last hour before the save. */
  busiestWatts?: number;
  /** When everything works at the same time. */
  fullWatts: number;
  /** What the present power plants could give on average, day and night. */
  capacityWatts: number;
  missingWatts: number;
  /** Share of the needed electricity that the machines got; 1 when there was enough. */
  satisfaction: number;
  consumers: PowerConsumer[];
  sources: { id: string; count: number; watts: number }[];
  /** A source from the editor feeds it. It is not in `capacityWatts`. */
  hasFreePower: boolean;
  /** Power sources that the player has not unlocked yet. */
  locked: string[];
}

export interface PowerConsumer {
  id: string;
  /** Zero when it is not known. */
  count: number;
  watts: number;
  /** It uses power in bursts, so `watts` is the highest use seen. */
  bursts: boolean;
}

export interface PlantChoices {
  planetId?: string;
  /** Whether the program lays out power plants there. */
  canBuild: boolean;
  sources: PlantSource[];
}

export interface PlantSource {
  sourceId: string;
  /** Kinds of poles that fit. */
  poles: string[];
  /** A belt brings fuel, so its speed matters. */
  usesBelt: boolean;
}

export interface PlantOrder {
  datasetId: string;
  planetId?: string;
  sourceId: string;
  fuelItemId?: string;
  megawatts: number;
  beltId?: string;
  poles?: PoleChoice;
}

export interface DesignedPlant {
  blueprint: ExportedBlueprint;
  /** What all copies together give all the time, without their own use. */
  watts: number;
  ownWatts: number;
  /** What the player brings, for all copies together. Zero means filling it once. */
  supplies: { itemId: string; perSecond: number }[];
  /** Whether it starts without any other power. */
  startsAlone: boolean;
}
