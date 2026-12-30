import type { FactoryPart, FactoryStyle } from '../../types/blueprint';
import type { BusDirection, BusSide, ProductionPlan } from '../../types/plan';
import { busDirectionOf, busSideOf } from '../../utils/bus';
import { runsBackwards } from '../../utils/smeltingGroup';

export const PARTS: Record<FactoryPart, { label: string; hint: string; suffix: string }> = {
  ALL: { label: 'Cała fabryka', hint: 'Doprowadzasz rudę. Piece i reszta fabryki są w jednym blueprincie.', suffix: '' },
  WITHOUT_SMELTING: { label: 'Bez pieców', hint: 'Doprowadzasz gotowe płyty. Piece skopiujesz osobno, wybierając „Same piece”.', suffix: ' (bez pieców)' },
  SMELTING: { label: 'Same piece', hint: 'Doprowadzasz rudę, odbierasz płyty i prowadzisz je do blueprintu bez pieców.', suffix: ' (piece)' },
};
export const PART_OPTIONS = (['ALL', 'WITHOUT_SMELTING', 'SMELTING'] as const).map((value) => ({ value, label: PARTS[value].label }));

/** The same parts when the furnaces stand together beside the factory. */
export const CENTRE_HINTS: Record<FactoryPart, string> = {
  ALL: 'Doprowadzasz rudę. Centrum przepalania stoi obok, a jego płyty wchodzą do fabryki taśmami.',
  WITHOUT_SMELTING: 'Doprowadzasz gotowe płyty. Centrum przepalania skopiujesz osobno, wybierając „Same piece”.',
  SMELTING: 'Samo centrum przepalania. Postaw je obok blueprintu „Bez pieców”: jego taśmy z płytami kończą się dokładnie tam, gdzie fabryka ma wejścia.',
};

const BUS_HINTS: Record<BusDirection, Record<BusSide, string>> = {
  VERTICAL: { BOTH: 'na obie strony', LEFT: 'w lewo', RIGHT: 'w prawo' },
  HORIZONTAL: { BOTH: 'na obie strony', LEFT: 'w dół', RIGHT: 'w górę' },
};
const RUNS: Record<BusDirection, [forwards: string, backwards: string]> = {
  VERTICAL: ['Z góry na dół', 'Z dołu do góry'],
  HORIZONTAL: ['Od lewej do prawej', 'Od prawej do lewej'],
};
const busHint = (side: BusSide, direction: BusDirection, isBackwards: boolean) =>
  `${RUNS[direction][isBackwards ? 1 : 0]} biegną równoległe taśmy, w grupach z przerwami. Rozdzielacze i taśmy podziemne prowadzą z nich odnogi ${BUS_HINTS[direction][side]}, do bloków produkcji.`;

export const STYLES: Record<FactoryStyle, { ports: string; wait: string }> = {
  COMPACT: {
    ports: 'Wejścia są u góry, wyjścia u dołu.',
    wait: 'Szukam ciasnego ułożenia maszyn, taśm i rur.',
  },
  MAIN_BUS: {
    ports: 'Wejścia są u góry, wyjścia u dołu. Main bus możesz w grze przedłużyć w dół i dostawić obok kolejne bloki.',
    wait: 'Układam main bus i bloki produkcji obok niego.',
  },
  CITY_BLOCKS: {
    ports: 'Wejścia są u góry, wyjścia u dołu. Kolejne bloki możesz w grze dostawić z każdej strony, łącząc tory na skrzyżowaniach.',
    wait: 'Układam bloki, tory i stacje.',
  },
};

const LAYOUT_HINTS: Record<Exclude<FactoryStyle, 'MAIN_BUS'>, string> = {
  COMPACT: 'Maszyny stoją jedna przy drugiej na jak najmniejszej powierzchni, połączone krótkimi taśmami.',
  CITY_BLOCKS:
    'Kwadratowe bloki, a między nimi tory. Surowce wchodzą taśmami i rurami do bloków u góry, pociągi rozwożą je dalej, a gotowe rzeczy wychodzą z bloków na dole.',
};
export const LINE_HINT = 'Linia części to jeden blok. Każdy rodzaj części ma w nim swoją sekcję, a skrzynie stoją wzdłuż przejścia w środku.';

/** What a layout of this style looks like. */
export function layoutHint(style: FactoryStyle, { logistics, smelting }: ProductionPlan): string {
  if (style !== 'MAIN_BUS') return LAYOUT_HINTS[style];
  const direction = busDirectionOf(logistics.busDirection);
  return busHint(busSideOf(logistics.busSide), direction, runsBackwards(smelting, direction));
}
