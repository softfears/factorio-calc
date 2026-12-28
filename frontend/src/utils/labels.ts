import type { Effect, RecipeKind } from '../types/gameData';
import type { FlowStatus } from '../types/layout';

export const RECIPE_KIND_LABELS: Record<RecipeKind, string> = {
  CRAFTING: 'Wytwarzanie',
  RECYCLING: 'Recykling',
  MINING: 'Wydobycie',
  PUMPING: 'Pompowanie',
  BOILING: 'Podgrzewanie',
  BURNING: 'Spalanie',
  HEATING: 'Wytwarzanie ciepła',
  GENERATING: 'Wytwarzanie prądu',
  SOLAR: 'Energia słoneczna',
  LIGHTNING: 'Energia piorunów',
  GROWING: 'Uprawa',
  SPOILING: 'Psucie się',
  ROCKET_LAUNCH: 'Start rakiety',
  RESEARCH: 'Badanie',
};

export const ITEM_GROUP_LABELS: Record<string, string> = {
  logistics: 'Logistyka',
  production: 'Produkcja',
  'intermediate-products': 'Półprodukty',
  space: 'Kosmos',
  combat: 'Walka',
  fluids: 'Ciecze',
  research: 'Badania',
};

export const EFFECT_LABELS: Record<Effect, string> = {
  speed: 'szybkość',
  productivity: 'produktywność',
  consumption: 'zużycie energii',
  quality: 'jakość',
};

export const FLOW_STATUS_LABELS: Record<FlowStatus, string> = {
  OK: 'Pracuje',
  BOTTLENECK: 'Wąskie gardło',
  STARVED: 'Brak dostaw',
  BLOCKED: 'Brak odbioru',
  IDLE: 'Nic nie płynie',
};
