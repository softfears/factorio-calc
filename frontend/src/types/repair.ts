import type { CityBlockSize, Compactness, Reinforcement } from './plan';
import type { TrialStatus } from './trial';

/** A factory that is built and played again until it keeps its plan (`/api/v1/repairs`). */

export type RepairStage = 'WAITING' | 'DOWNLOADING_GAME' | 'ARRANGING' | 'PLAYING' | 'DONE' | 'FAILED';

/** How the factory differs from its plan. */
export interface RepairChanges {
  reinforcement: Reinforcement;
  /** Missing in a city. */
  compactness?: Compactness;
  /** Missing outside a city, and for the size that the program chooses. */
  cityBlockSize?: CityBlockSize;
}

export interface RepairAttempt {
  changes: RepairChanges;
  result: 'WORKS' | 'BELOW_PLAN' | 'BROKEN_CONNECTIONS' | 'IMPOSSIBLE';
  /** Part of the plan that the factory reaches with the product it makes least of. */
  reached: number;
}

export interface RepairOutcome {
  /** Those of the best blueprint. */
  changes: RepairChanges;
  works: boolean;
  /** Whether it is better than the factory was before. */
  isBetter: boolean;
  before: number;
  after: number;
  /** Missing when the best blueprint was not played. */
  trialId?: string;
}

export interface RepairStatus {
  id: string;
  stage: RepairStage;
  mostAttempts: number;
  /** The game that is being played. */
  trial?: TrialStatus;
  /** The first one is the factory as it was. */
  attempts: RepairAttempt[];
  /** Why it failed. */
  problem?: string;
  outcome?: RepairOutcome;
}
