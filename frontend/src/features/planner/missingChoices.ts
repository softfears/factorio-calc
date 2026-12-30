import type { LayoutArrangement } from '../../types/layout';

/** Parts of the dialog, by the ids of their elements. */
export type SchemePart = 'scheme-goal' | 'scheme-style' | 'scheme-robots' | 'scheme-labs' | 'scheme-parts-line' | 'scheme-assemblers' | 'scheme-inserters' | 'scheme-belts' | 'scheme-smelting' | 'scheme-modules' | 'scheme-flooring' | 'scheme-defence' | 'scheme-power';

export interface MissingChoice {
  label: string;
  /** Where the user can make up for it. */
  part: SchemePart;
}

export interface SchemeAnswers {
  goal: 'PACKS' | 'PARTS' | 'PRODUCTS' | 'CALCULATOR' | 'POWER';
  hasPacks: boolean;
  /** The base alone already makes what is asked for. */
  hasEnough: boolean;
  perMinute: number | undefined;
  hasParts: boolean;
  /** Every chosen part has an amount. */
  hasStocks: boolean;
  hasFillingTime: boolean;
  /** The line says how fast it makes every chosen part. */
  hasPartRates: boolean;
  hasPartsLineSide: boolean;
  /** The factory of parts is added to one that is already there. */
  isPartsBeside: boolean;
  hasPowerPlantSize: boolean;
  arrangement: LayoutArrangement | undefined;
  /** False on a space platform. */
  canUseRobots: boolean;
  hasRobotChoice: boolean;
  hasLabs: boolean | undefined;
  /** The level of the laboratory speed research is known, even if it is none. */
  hasLabSpeed: boolean;
  /** False when the factory itself makes parts, or none can be made here. */
  canHavePartsLine: boolean;
  hasPartsLine: boolean | undefined;
  hasAssembler: boolean;
  hasInserter: boolean;
  hasBelt: boolean;
  hasSmelting: boolean;
  isModulesDecided: boolean;
  /** Modules were chosen, but not how good they are. */
  lacksModuleTier: boolean;
  /** False on a space platform, where nothing covers the ground. */
  canPave: boolean;
  isFlooringDecided: boolean;
  /** False where nothing attacks. */
  canDefend: boolean;
  isDefenceDecided: boolean;
  isPowerDecided: boolean;
}

/** What the user has not chosen yet, from the top of the dialog to the bottom. Only questions that are on the screen count. */
export function missingChoices(answers: SchemeAnswers): MissingChoice[] {
  const { goal } = answers;
  const makesProducts = goal !== 'POWER';
  const asksForLabs = goal === 'PACKS' && answers.hasPacks;
  const chooses = answers.canHavePartsLine && answers.hasPartsLine === true;
  const questions: [isMissing: boolean, label: string, part: SchemePart][] = [
    [goal === 'PACKS' && !answers.hasPacks, 'Pakiety nauki', 'scheme-goal'],
    [goal === 'PACKS' && answers.perMinute === undefined, 'Ile nauki na minutę (SPM)', 'scheme-goal'],
    [goal === 'PACKS' && answers.hasPacks && answers.hasEnough, 'Pakiety, których baza robi za mało', 'scheme-goal'],
    [goal === 'PRODUCTS' && answers.perMinute === undefined, 'Ile każdego produktu na minutę', 'scheme-goal'],
    [goal === 'PARTS' && !answers.hasParts, 'Części, które ma robić fabryka', 'scheme-goal'],
    [goal === 'PARTS' && answers.hasParts && !answers.hasStocks, 'Ile sztuk każdej części', 'scheme-goal'],
    [goal === 'PARTS' && !answers.hasFillingTime, 'W ile minut napełnić skrzynie', 'scheme-goal'],
    [answers.arrangement === undefined, 'Jak ułożyć: zwarta fabryka, main bus czy city blocks', 'scheme-style'],
    [makesProducts && answers.canUseRobots && !answers.hasRobotChoice, 'Sieć logistyczna: z robotami czy bez', 'scheme-robots'],
    [asksForLabs && answers.hasLabs === undefined, 'Laboratoria: z nimi czy bez', 'scheme-labs'],
    [asksForLabs && answers.hasLabs === true && !answers.hasLabSpeed, 'Laboratoria: Twój poziom Lab research speed', 'scheme-labs'],
    [answers.canHavePartsLine && answers.hasPartsLine === undefined, 'Linia części obok fabryki: z nią czy bez', 'scheme-parts-line'],
    [chooses && !answers.hasParts, 'Części, które ma robić linia', 'scheme-parts-line'],
    [chooses && answers.hasParts && !answers.hasPartRates, 'Ile każdej części na minutę lub sekundę', 'scheme-parts-line'],
    [answers.isPartsBeside && !answers.hasPartsLineSide, 'Fabryka części: po której stronie', 'scheme-parts-line'],
    [chooses && !answers.hasPartsLineSide, 'Linia części: po której stronie fabryki', 'scheme-parts-line'],
    [makesProducts && !answers.hasAssembler, 'Maszyny montażowe: który tier', 'scheme-assemblers'],
    [makesProducts && !answers.hasInserter, 'Najlepsze podajniki, jakie masz', 'scheme-inserters'],
    [!answers.hasBelt, 'Rodzaj taśm', 'scheme-belts'],
    [makesProducts && !answers.hasSmelting, 'Przepalanie rudy: razem z fabryką, w centrum obok czy osobno', 'scheme-smelting'],
    [makesProducts && !answers.isModulesDecided, 'Moduły w maszynach: jakie czy bez', 'scheme-modules'],
    [makesProducts && answers.lacksModuleTier, 'Poziom modułów', 'scheme-modules'],
    [makesProducts && answers.canPave && !answers.isFlooringDecided, 'Podłoże: które czy bez', 'scheme-flooring'],
    [makesProducts && answers.canDefend && !answers.isDefenceDecided, 'Obrona wokół fabryki: jaka czy bez', 'scheme-defence'],
    [!answers.isPowerDecided, 'Skąd prąd: elektrownia czy bez', 'scheme-power'],
    [goal === 'POWER' && !answers.hasPowerPlantSize, 'Moc elektrowni', 'scheme-power'],
  ];
  return questions.filter(([isMissing]) => isMissing).map(([, label, part]) => ({ label, part }));
}
