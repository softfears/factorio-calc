import { Field } from '../../components/fields';
import type { BusDirection, PackBlockStyle } from '../../types/plan';
import { busDirectionOf, packBlockStyleOf } from '../../utils/bus';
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
    text: 'Każdy pakiet ma swoje rzędy w poprzek busa, kolejny pakiet stoi niżej. Wąski, wysoki i najłatwiejszy do czytania.',
    turned: { name: 'Jeden za drugim', text: 'Każdy pakiet ma swoje kolumny w poprzek busa, kolejny pakiet stoi dalej na prawo. Niski, długi i najłatwiejszy do czytania.' },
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
];

/** A quarter turn to the left, stretched to the same size. */
const TURNED = 'matrix(0 -0.5625 1.7778 0 0 72)';

function Sketch({ bus, places, isTurned }: Pick<Style, 'bus' | 'places'> & { isTurned: boolean }) {
  return (
    <svg viewBox="0 0 128 72" aria-hidden>
      <g transform={isTurned ? TURNED : undefined}>
        {[56, 60, 64, 68, 72].map((x) => (
          <path key={x} d={`M${x} 0V${bus}`} stroke="var(--accent)" strokeWidth="2.5" />
        ))}
        {places.map(([x, y, width], index) => (
          <g key={COLORS[index]} fill={COLORS[index]}>
            <rect x={x} y={y} width={width} height="4" rx="1" />
            <rect x={x} y={y + 5.5} width={width} height="4" rx="1" />
          </g>
        ))}
      </g>
    </svg>
  );
}

interface PackBlockPickerProps {
  style: PackBlockStyle | undefined;
  direction: BusDirection | undefined;
  onChange: (style: PackBlockStyle) => void;
}

/** How the machines for science packs stand at the end of the main bus. */
export function PackBlockPicker({ style, direction, onChange }: PackBlockPickerProps) {
  const chosen = packBlockStyleOf(style);
  const isTurned = busDirectionOf(direction) === 'HORIZONTAL';
  return (
    <div className={styles.packBlock}>
      <Field label="Jak ułożyć blok pakietów naukowych">
        <div className={research.labSchemes} role="group" aria-label="Jak ułożyć blok pakietów naukowych">
          {STYLES.map(({ id, name, text, turned, bus, places }) => (
            <button key={id} type="button" className={research.place} aria-pressed={id === chosen} onClick={() => onChange(id)}>
              <Sketch bus={bus} places={places} isTurned={isTurned} />
              <b>{(isTurned && turned?.name) || name}</b>
              <span>{(isTurned && turned?.text) || text}</span>
            </button>
          ))}
        </div>
      </Field>
      <p className={styles.note}>Blok stoi tuż za końcem main busa. Odstępy w nim zależą od suwaka kompaktowości.</p>
    </div>
  );
}
