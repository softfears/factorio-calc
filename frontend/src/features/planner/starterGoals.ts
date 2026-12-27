import type { ProductionTarget } from '../../types/plan';

interface StarterGoal {
  id: string;
  name: string;
  items: string[];
  perMinute: number;
}

/** What a planet is worth visiting for besides its science pack. */
const PLANET_GOALS: Record<string, StarterGoal[]> = {
  vulcanus: [
    { id: 'metals', name: 'Płyty z lawy: żelazo, miedź i stal', items: ['iron-plate', 'copper-plate', 'steel-plate'], perMinute: 600 },
    { id: 'tungsten', name: 'Płyty wolframowe', items: ['tungsten-plate'], perMinute: 60 },
  ],
  fulgora: [{ id: 'holmium', name: 'Płyty z holmu', items: ['holmium-plate'], perMinute: 60 }],
  gleba: [
    { id: 'plastic', name: 'Plastik i siarka z upraw', items: ['plastic-bar', 'sulfur'], perMinute: 120 },
    { id: 'carbon-fiber', name: 'Włókno węglowe', items: ['carbon-fiber'], perMinute: 60 },
  ],
  aquilo: [
    { id: 'fusion', name: 'Ogniwa fuzyjne', items: ['fusion-power-cell'], perMinute: 10 },
    { id: 'quantum', name: 'Procesory kwantowe', items: ['quantum-processor'], perMinute: 10 },
  ],
  'shattered-planet': [
    { id: 'thrusters', name: 'Paliwo do silników platformy', items: ['thruster-fuel', 'thruster-oxidizer'], perMinute: 3600 },
  ],
};

/** Typical products of a factory on this planet other than science. */
export const starterGoals = (planetId: string | undefined): StarterGoal[] => PLANET_GOALS[planetId ?? ''] ?? [];

export const DEFAULT_PACKS_PER_MINUTE = 45;

export const toTargets = (items: readonly string[], perMinute: number): ProductionTarget[] =>
  items.map((itemId) => ({ itemId, amount: perMinute, unit: 'PER_MINUTE' }));
