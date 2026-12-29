import type { PlaceNeed, PlantChoices, PlantSource } from '../types/powerPlant';

const WATTS = 1e6;

/** `ADD` fills the gap beside the present power plants, `REPLACE` covers the whole factory, `OWN` is a typed number. */
export type PlantGoal = 'ADD' | 'REPLACE' | 'OWN';

/** Everything that the player chooses. Nothing is chosen for them. */
export interface PlantAnswers {
  goal?: PlantGoal;
  /** Typed power. */
  megawatts?: number;
  /** Extra power for later, as a share of the need. */
  reserve?: number;
  sourceId?: string;
  fuelItemId?: string;
  beltId?: string;
  poleId?: string;
}

/** Choices of one planet; games with a single planet do not name it. */
export const choicesFor = (all: PlantChoices[], planetId: string | undefined) =>
  all.find((choices) => choices.planetId === planetId) ?? (all.length === 1 ? all[0] : undefined);

/** Power to order, or nothing until it is chosen. Rounded up, because the plant has to cover the need. */
export function orderedMegawatts({ goal, megawatts, reserve }: PlantAnswers, need: PlaceNeed | undefined): number | undefined {
  if (goal === 'OWN') return megawatts !== undefined && megawatts > 0 ? megawatts : undefined;
  if (goal === undefined || need === undefined || reserve === undefined) return undefined;
  const watts = goal === 'ADD' ? Math.max(0, need.fullWatts * (1 + reserve) - need.capacityWatts) : need.fullWatts * (1 + reserve);
  return watts > 0 ? Math.max(0.1, Math.ceil((watts / WATTS) * 10 - 1e-6) / 10) : undefined;
}

/** What is still to choose, in the order of the form. */
export function missingPlantChoices(answers: PlantAnswers, source: PlantSource | undefined, hasFuels: boolean): string[] {
  const { goal, megawatts, reserve, fuelItemId, beltId, poleId } = answers;
  return [
    goal === undefined && 'ile prądu ma dać elektrownia',
    goal === 'OWN' && !megawatts && 'moc w megawatach',
    goal !== undefined && goal !== 'OWN' && reserve === undefined && 'zapas na rozbudowę',
    source === undefined && 'rodzaj elektrowni',
    source && hasFuels && fuelItemId === undefined && 'paliwo',
    source?.usesBelt && beltId === undefined && 'taśma z paliwem',
    source && poleId === undefined && 'słupy',
  ].filter((label) => typeof label === 'string');
}
