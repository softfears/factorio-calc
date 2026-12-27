import type { FactoryLayout } from './layout';
import type { MachineSetup } from './plan';

/** Blueprints copied from the game (`/api/v1/blueprints`). */

export interface MachineGroup {
  id: string;
  machineId: string;
  /** Missing when the blueprint does not say, as with furnaces and drills. */
  recipeId?: string;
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

export interface PlacedBlueprint {
  layout: FactoryLayout;
  warnings: string[];
}
