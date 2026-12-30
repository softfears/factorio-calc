import { useState } from 'react';
import { Field } from '../../components/fields';
import type { FactoryStyle } from '../../types/blueprint';
import type { Compactness } from '../../types/plan';
import { COMPACTNESS_NAMES, compactnessOf } from '../../utils/bus';
import styles from './planner.module.css';

/** Blocks of a city have a fixed size. */
export type PackedStyle = Exclude<FactoryStyle, 'CITY_BLOCKS'>;

/** From left to right. */
const LEVELS: { value: Compactness; name: string; hints: Record<PackedStyle, string> }[] = [
  {
    value: 'LOOSE',
    name: COMPACTNESS_NAMES.LOOSE,
    hints: {
      MAIN_BUS: 'Każdy blok stoi przy samym busie, ma na nim własną taśmę i wolne pasy wokół siebie. Najwięcej miejsca na późniejsze zmiany.',
      COMPACT: 'Między maszynami jest miejsce, żeby przejść i coś potem dostawić.',
    },
  },
  {
    value: 'NORMAL',
    name: COMPACTNESS_NAMES.NORMAL,
    hints: {
      MAIN_BUS: 'Bloki, które robią to samo, dzielą taśmy busa i stoją bliżej siebie. Około jednej czwartej mniejszy niż luźny.',
      COMPACT: 'Mniejsze przerwy. Program bierze pierwsze dobre ułożenie, więc jest gotowe najszybciej.',
    },
  },
  {
    value: 'TIGHT',
    name: COMPACTNESS_NAMES.TIGHT,
    hints: {
      MAIN_BUS: 'Małe bloki stoją też jeden za drugim, a puste pasy między blokami znikają. Około 40% mniejszy niż luźny.',
      COMPACT: 'Program ściska fabrykę, aż nie da się już zabrać żadnego rzędu ani kolumny pól.',
    },
  },
  {
    value: 'TIGHTEST',
    name: COMPACTNESS_NAMES.TIGHTEST,
    hints: {
      MAIN_BUS: 'Fabryka ściśnięta także na szerokość, najmniejsza z wielu prób. Prawie o połowę mniejsza niż luźna, ale układa się dłużej i trudno coś potem dostawić.',
      COMPACT: 'Program ściska jak przy „Ciasny”, ale próbuje dłużej. Układanie trwa kilka razy dłużej, a fabryka wychodzi zwykle tylko trochę mniejsza.',
    },
  },
];

interface CompactnessSliderProps {
  style: PackedStyle;
  compactness: Compactness | undefined;
  onChange: (compactness: Compactness) => void;
}

/** How tightly the factory is packed. */
export function CompactnessSlider({ style, compactness, onChange }: CompactnessSliderProps) {
  const chosen = LEVELS.findIndex(({ value }) => value === compactnessOf(compactness));
  /** While the slider is being dragged. A new factory is laid out only when it is let go. */
  const [dragged, setDragged] = useState<number>();
  const shown = dragged ?? chosen;
  const level = LEVELS[shown];
  const accept = () => {
    setDragged(undefined);
    if (level && shown !== chosen) onChange(level.value);
  };
  return (
    <div className={styles.busSide}>
      <Field label="Kompaktowość">
        <div className={styles.compactness}>
          <input
            type="range"
            min={0}
            max={LEVELS.length - 1}
            step={1}
            value={shown}
            aria-label="Kompaktowość"
            aria-valuetext={level?.name}
            onChange={(event) => setDragged(Number(event.target.value))}
            onPointerUp={accept}
            onKeyUp={accept}
            onBlur={accept}
          />
          <div className={styles.compactnessNames} aria-hidden>
            {LEVELS.map(({ value, name }, index) => (
              <span key={value} data-chosen={index === shown || undefined}>
                {name}
              </span>
            ))}
          </div>
        </div>
      </Field>
      <p className={styles.note}>{level?.hints[style]}</p>
    </div>
  );
}
