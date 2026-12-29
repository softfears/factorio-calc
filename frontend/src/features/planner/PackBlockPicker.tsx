import { Field } from '../../components/fields';
import type { BusDirection, PackBlockStyle, Smelting } from '../../types/plan';
import { busDirectionOf, packBlockStyleOf } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { runsBackwards } from '../../utils/smeltingGroup';
import research from '../research/research.module.css';
import styles from './planner.module.css';

/** Red, green, military, blue, purple and yellow packs. */
const COLORS = ['#c0484d', '#4f9d57', '#8b8f96', '#4e8fc0', '#9a5cb8', '#d3b23c'];

type Place = [x: number, y: number, width: number];

interface Style {
  id: PackBlockStyle;
  /** Beside a vertical bus. The whole block turns with a horizontal one, so what stood below stands on the right then. */
  name: string;
  text: string;
  turned?: { name: string; text: string };
  /** Where the bus ends. */
  bus: number;
  /** Two rows of machines for each pack. */
  places: Place[];
  /** Makers of what the packs share. */
  parts?: Place[];
}

const STYLES: Style[] = [
  {
    id: 'PUZZLE',
    name: 'Ciasna układanka',
    text: 'Program przymierza bloki jak puzzle i wybiera najmniejszy układ, jaki znajdzie.',
    bus: 16,
    places: [[34, 20, 18], [55, 20, 18], [34, 38, 18], [76, 20, 20], [55, 38, 41], [34, 56, 30]],
  },
  {
    id: 'STACK',
    name: 'Jeden pod drugim',
    text: 'Każdy pakiet ma swoje rzędy w poprzek busa, kolejny pakiet stoi za poprzednim. Wąski, wysoki i najłatwiejszy do czytania.',
    turned: { name: 'Jeden za drugim', text: 'Każdy pakiet ma swoje kolumny w poprzek busa, kolejny pakiet stoi za poprzednim. Niski, długi i najłatwiejszy do czytania.' },
    bus: 4,
    places: [[52, 6, 24], [52, 17, 24], [52, 28, 24], [52, 39, 24], [52, 50, 24], [52, 61, 24]],
  },
  {
    id: 'GRID',
    name: 'Równe kolumny',
    text: 'Pakiety w kilku kolumnach obok siebie, blok jest mniej więcej kwadratowy.',
    turned: { name: 'Równe rzędy', text: 'Pakiety w kilku rzędach jeden pod drugim, blok jest mniej więcej kwadratowy.' },
    bus: 16,
    places: [[36, 20, 26], [36, 38, 26], [36, 56, 26], [66, 20, 26], [66, 38, 26], [66, 56, 26]],
  },
  {
    id: 'LINE',
    name: 'Jeden rząd',
    text: 'Wszystkie pakiety obok siebie w jednym niskim, szerokim rzędzie.',
    turned: { name: 'Jedna kolumna', text: 'Wszystkie pakiety jeden pod drugim w jednej wąskiej, wysokiej kolumnie.' },
    bus: 28,
    places: [[4, 34, 17], [25, 34, 17], [46, 34, 17], [67, 34, 17], [88, 34, 17], [109, 34, 15]],
  },
  {
    id: 'FACTORIES',
    name: 'Minifabryki przy szynie',
    text: 'Main bus to sama szyna ze wspólnymi materiałami, a obok stoją zwarte fabryki pakietów. Każda sama robi swoje części, na przykład czerwony i zielony pakiet razem.',
    bus: 72,
    places: [[84, 22, 17], [103, 22, 17], [30, 25, 20], [84, 40, 30], [24, 44, 26], [84, 58, 36]],
    parts: [[18, 5, 32], [84, 5, 26]],
  },
];

/** A quarter turn to the left, stretched to the same size. */
const TURNED = 'matrix(0 -0.5625 1.7778 0 0 72)';

function Rows({ place: [x, y, width], color }: { place: Place; color: string | undefined }) {
  return (
    <g fill={color}>
      <rect x={x} y={y} width={width} height="4" rx="1" />
      <rect x={x} y={y + 5.5} width={width} height="4" rx="1" />
    </g>
  );
}

function Sketch({ bus, places, parts = [], isTurned, isBackwards }: Pick<Style, 'bus' | 'places' | 'parts'> & { isTurned: boolean; isBackwards: boolean }) {
  return (
    <svg viewBox="0 0 128 72" aria-hidden>
      <g transform={cx(isBackwards && 'rotate(180 64 36)', isTurned && TURNED) || undefined}>
        {[56, 60, 64, 68, 72].map((x) => (
          <path key={x} d={`M${x} 0V${bus}`} stroke="var(--accent)" strokeWidth="2.5" />
        ))}
        {parts.map((place) => (
          <Rows key={place.join()} place={place} color="var(--text-muted)" />
        ))}
        {places.map((place, index) => (
          <Rows key={COLORS[index]} place={place} color={COLORS[index]} />
        ))}
      </g>
    </svg>
  );
}

interface PackBlockPickerProps {
  style: PackBlockStyle | undefined;
  direction: BusDirection | undefined;
  smelting: Smelting | undefined;
  onChange: (style: PackBlockStyle) => void;
}

/** How the machines for science packs stand: in a block at the end of the main bus or in factories beside it. */
export function PackBlockPicker({ style, direction, smelting, onChange }: PackBlockPickerProps) {
  const chosen = packBlockStyleOf(style);
  const isTurned = busDirectionOf(direction) === 'HORIZONTAL';
  const isBackwards = runsBackwards(smelting, busDirectionOf(direction));
  return (
    <div className={styles.packBlock}>
      <Field label="Jak ułożyć pakiety naukowe">
        <div className={research.labSchemes} role="group" aria-label="Jak ułożyć pakiety naukowe">
          {STYLES.map(({ id, name, text, turned, bus, places, parts }) => (
            <button key={id} type="button" className={research.place} aria-pressed={id === chosen} onClick={() => onChange(id)}>
              <Sketch bus={bus} places={places} parts={parts} isTurned={isTurned} isBackwards={isBackwards} />
              <b>{(isTurned && turned?.name) || name}</b>
              <span>{(isTurned && turned?.text) || text}</span>
            </button>
          ))}
        </div>
      </Field>
      <p className={styles.note}>
        {chosen === 'FACTORIES' ? 'Stronę minifabryk wybierasz tak samo jak dla zwykłego busa.' : 'Blok stoi tuż za końcem main busa.'} Odstępy zależą od suwaka
        kompaktowości.
      </p>
    </div>
  );
}
