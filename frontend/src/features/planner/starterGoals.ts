import type { ProductionTarget } from '../../types/plan';

interface StarterGoal {
  id: string;
  name: string;
  items: string[];
  /** Suggested amount of each item when it differs from the usual pace of science. */
  perMinute?: number;
}

const FIRST_PACKS = ['automation-science-pack', 'logistic-science-pack'];
const BLUE_PACKS = [...FIRST_PACKS, 'military-science-pack', 'chemical-science-pack'];

const NAUVIS_GOALS: StarterGoal[] = [
  { id: 'start', name: 'Początek gry: czerwona i zielona nauka', items: FIRST_PACKS },
  { id: 'blue', name: 'Środek gry: do niebieskiej nauki, z wojskową', items: BLUE_PACKS },
  { id: 'rocket', name: 'Przed rakietą: także fioletowa i żółta', items: [...BLUE_PACKS, 'production-science-pack', 'utility-science-pack'] },
];

/** Goals typical for a planet: its science pack and what it is worth visiting for. */
const PLANET_GOALS: Record<string, StarterGoal[]> = {
  vulcanus: [
    { id: 'science', name: 'Nauka metalurgiczna', items: ['metallurgic-science-pack'] },
    { id: 'metals', name: 'Płyty z lawy: żelazo, miedź i stal', items: ['iron-plate', 'copper-plate', 'steel-plate'], perMinute: 600 },
    { id: 'tungsten', name: 'Płyty wolframowe', items: ['tungsten-plate'], perMinute: 60 },
  ],
  fulgora: [
    { id: 'science', name: 'Nauka elektromagnetyczna', items: ['electromagnetic-science-pack'] },
    { id: 'holmium', name: 'Płyty z holmu', items: ['holmium-plate'], perMinute: 60 },
  ],
  gleba: [
    { id: 'science', name: 'Nauka rolnicza', items: ['agricultural-science-pack'] },
    { id: 'plastic', name: 'Plastik i siarka z upraw', items: ['plastic-bar', 'sulfur'], perMinute: 120 },
    { id: 'carbon-fiber', name: 'Włókno węglowe', items: ['carbon-fiber'], perMinute: 60 },
  ],
  aquilo: [
    { id: 'science', name: 'Nauka kriogeniczna', items: ['cryogenic-science-pack'] },
    { id: 'fusion', name: 'Ogniwa fuzyjne', items: ['fusion-power-cell'], perMinute: 10 },
    { id: 'quantum', name: 'Procesory kwantowe', items: ['quantum-processor'], perMinute: 10 },
  ],
  'shattered-planet': [
    { id: 'science', name: 'Nauka prometowa', items: ['promethium-science-pack'] },
    { id: 'thrusters', name: 'Paliwo do silników platformy', items: ['thruster-fuel', 'thruster-oxidizer'], perMinute: 3600 },
  ],
};

/** Typical first goals of a factory on this planet, for a project without targets. */
export const starterGoals = (planetId: string | undefined): StarterGoal[] => PLANET_GOALS[planetId ?? ''] ?? NAUVIS_GOALS;

export const DEFAULT_PACKS_PER_MINUTE = 45;

export const toTargets = (items: readonly string[], perMinute: number): ProductionTarget[] =>
  items.map((itemId) => ({ itemId, amount: perMinute, unit: 'PER_MINUTE' }));
