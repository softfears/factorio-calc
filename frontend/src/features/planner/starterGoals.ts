import type { ProductionTarget } from '../../types/plan';

/** Typical first goals of a main bus, for a project without targets. */
export const STARTER_GOALS = [
  { id: 'start', name: 'Początek gry: czerwona i zielona nauka', items: ['automation-science-pack', 'logistic-science-pack'] },
  {
    id: 'blue',
    name: 'Środek gry: do niebieskiej nauki, z wojskową',
    items: ['automation-science-pack', 'logistic-science-pack', 'military-science-pack', 'chemical-science-pack'],
  },
  {
    id: 'rocket',
    name: 'Przed rakietą: także fioletowa i żółta',
    items: [
      'automation-science-pack',
      'logistic-science-pack',
      'military-science-pack',
      'chemical-science-pack',
      'production-science-pack',
      'utility-science-pack',
    ],
  },
] as const;

export const DEFAULT_PACKS_PER_MINUTE = 45;

export const toTargets = (items: readonly string[], perMinute: number): ProductionTarget[] =>
  items.map((itemId) => ({ itemId, amount: perMinute, unit: 'PER_MINUTE' }));
