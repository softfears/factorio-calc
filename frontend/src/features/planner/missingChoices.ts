import type { LayoutArrangement } from '../../types/layout';

/** Parts of the dialog, by the ids of their elements. */
export type SchemePart = 'scheme-goal' | 'scheme-style' | 'scheme-labs' | 'scheme-belts' | 'scheme-smelting' | 'scheme-flooring' | 'scheme-power';

export interface MissingChoice {
  label: string;
  /** Where the user can make up for it. */
  part: SchemePart;
}

export interface SchemeAnswers {
  goal: 'PACKS' | 'PRODUCTS' | 'CALCULATOR' | 'POWER';
  hasPacks: boolean;
  perMinute: number | undefined;
  hasPowerPlantSize: boolean;
  arrangement: LayoutArrangement | undefined;
  /** Whether any technology can be researched with the chosen packs. */
  canResearch: boolean;
  hasLabs: boolean | undefined;
  hasTechnology: boolean;
  hasBelt: boolean;
  hasSmelting: boolean;
  /** False on a space platform, where nothing covers the ground. */
  canPave: boolean;
  isFlooringDecided: boolean;
  isPowerDecided: boolean;
}

/** What the user has not chosen yet, from the top of the dialog to the bottom. Only questions that are on the screen count. */
export function missingChoices(answers: SchemeAnswers): MissingChoice[] {
  const { goal } = answers;
  const makesProducts = goal !== 'POWER';
  const asksForLabs = goal === 'PACKS' && answers.hasPacks && answers.canResearch;
  const questions: [isMissing: boolean, label: string, part: SchemePart][] = [
    [goal === 'PACKS' && !answers.hasPacks, 'Pakiety nauki', 'scheme-goal'],
    [goal === 'PACKS' && answers.perMinute === undefined, 'Ile nauki na minutę (SPM)', 'scheme-goal'],
    [goal === 'PRODUCTS' && answers.perMinute === undefined, 'Ile każdego produktu na minutę', 'scheme-goal'],
    [answers.arrangement === undefined, 'Jak ułożyć: zwarta fabryka czy main bus', 'scheme-style'],
    [asksForLabs && answers.hasLabs === undefined, 'Laboratoria: z nimi czy bez', 'scheme-labs'],
    [asksForLabs && answers.hasLabs === true && !answers.hasTechnology, 'Technologia dla laboratoriów', 'scheme-labs'],
    [!answers.hasBelt, 'Rodzaj taśm', 'scheme-belts'],
    [makesProducts && !answers.hasSmelting, 'Przepalanie rudy: razem z fabryką czy osobno', 'scheme-smelting'],
    [makesProducts && answers.canPave && !answers.isFlooringDecided, 'Podłoże: które czy bez', 'scheme-flooring'],
    [!answers.isPowerDecided, 'Skąd prąd: elektrownia czy bez', 'scheme-power'],
    [goal === 'POWER' && !answers.hasPowerPlantSize, 'Moc elektrowni', 'scheme-power'],
  ];
  return questions.filter(([isMissing]) => isMissing).map(([, label, part]) => ({ label, part }));
}
