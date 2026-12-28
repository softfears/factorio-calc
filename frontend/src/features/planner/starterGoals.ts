import type { ProductionTarget } from '../../types/plan';

interface StarterGoal {
  id: string;
  name: string;
  items: string[];
}

/** What a planet is worth visiting for besides its science pack. */
const PLANET_GOALS: Record<string, StarterGoal[]> = {
  vulcanus: [
    { id: 'metals', name: 'Płyty z lawy: żelazo, miedź i stal', items: ['iron-plate', 'copper-plate', 'steel-plate'] },
    { id: 'tungsten', name: 'Płyty wolframowe', items: ['tungsten-plate'] },
  ],
  fulgora: [{ id: 'holmium', name: 'Płyty z holmu', items: ['holmium-plate'] }],
  gleba: [
    { id: 'plastic', name: 'Plastik i siarka z upraw', items: ['plastic-bar', 'sulfur'] },
    { id: 'carbon-fiber', name: 'Włókno węglowe', items: ['carbon-fiber'] },
  ],
  aquilo: [
    { id: 'fusion', name: 'Ogniwa fuzyjne', items: ['fusion-power-cell'] },
    { id: 'quantum', name: 'Procesory kwantowe', items: ['quantum-processor'] },
  ],
  'shattered-planet': [
    { id: 'thrusters', name: 'Paliwo do silników platformy', items: ['thruster-fuel', 'thruster-oxidizer'] },
  ],
};

/** Typical products of a factory on this planet other than science. */
export const starterGoals = (planetId: string | undefined): StarterGoal[] => PLANET_GOALS[planetId ?? ''] ?? [];

export const toTargets = (items: readonly string[], perMinute: number): ProductionTarget[] =>
  items.map((itemId) => ({ itemId, amount: perMinute, unit: 'PER_MINUTE' }));
