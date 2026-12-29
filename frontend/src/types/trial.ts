import type { Finding } from './world';

/** A blueprint built and played in the real game (`/api/v1/trials`). Positions count from the corner of the blueprint. */

/** How much the factory gets: full belts, as much as the signs say, 30% less, or belts with one lane filled. */
export type Supply = 'FULL' | 'PLANNED' | 'REDUCED' | 'ONE_LANE';

export type TrialStage = 'WAITING' | 'DOWNLOADING_GAME' | 'BUILDING' | 'PLAYING' | 'STARTING' | 'DONE' | 'FAILED';

export interface TrialProduct {
  itemId: string;
  /** Leaves the factory, or is used up by its laboratories. */
  kind: 'MADE' | 'RESEARCHED';
  /** Per second, like `measured`. */
  planned: number;
  measured: number;
}

export interface TrialReport {
  works: boolean;
  /** Item that is made least of for what the factory needs, when that alone shows that it cannot work. */
  lacking?: string;
  /** Game time from empty belts to the plan. It comes after the rest of the report, and may stay unknown. */
  startMinutes?: number;
  /** `false` when the time ran out while the factory may still have been getting faster. */
  isComplete: boolean;
  gameVersion: string;
  /** Buildings that the game did not put up. */
  notBuilt: Record<string, number>;
  /** Ends of belts and pipes that were not found, so nothing was connected to them. */
  lostPorts: number;
  /** Inputs that machines waited for. */
  shortInputs: string[];
  findings: Finding[];
}

export interface TrialStatus {
  id: string;
  stage: TrialStage;
  /** Game time that has passed. */
  minutes: number;
  /** When it ends at the latest. */
  totalMinutes: number;
  products: TrialProduct[];
  /** Why it failed. */
  problem?: string;
  /** There from the stage `STARTING`. */
  report?: TrialReport;
}
