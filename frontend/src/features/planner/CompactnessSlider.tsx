import { useState } from 'react';
import { Field } from '../../components/fields';
import type { Compactness } from '../../types/plan';
import { compactnessOf } from '../../utils/bus';
import styles from './planner.module.css';

/** From left to right. */
const LEVELS: { value: Compactness; name: string; hint: string }[] = [
  {
    value: 'LOOSE',
    name: 'Luźny',
    hint: 'Każdy blok stoi przy samym busie, ma na nim własną taśmę i wolne pasy wokół siebie. Najwięcej miejsca na późniejsze zmiany.',
  },
  {
    value: 'NORMAL',
    name: 'Zwykły',
    hint: 'Bloki, które robią to samo, dzielą taśmy busa i stoją bliżej siebie. Około jednej czwartej mniejszy niż luźny.',
  },
  {
    value: 'TIGHT',
    name: 'Ciasny',
    hint: 'Małe bloki stoją też jeden za drugim, a puste pasy między blokami znikają. Około 40% mniejszy niż luźny.',
  },
  {
    value: 'TIGHTEST',
    name: 'Najciaśniejszy',
    hint: 'Fabryka ściśnięta także na szerokość, najmniejsza z wielu prób. Prawie o połowę mniejsza niż luźna, ale układa się dłużej i trudno coś potem dostawić.',
  },
];

interface CompactnessSliderProps {
  compactness: Compactness | undefined;
  onChange: (compactness: Compactness) => void;
}

/** How tightly production blocks are packed around the main bus. */
export function CompactnessSlider({ compactness, onChange }: CompactnessSliderProps) {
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
      <Field label="Kompaktowość main busa">
        <div className={styles.compactness}>
          <input
            type="range"
            min={0}
            max={LEVELS.length - 1}
            step={1}
            value={shown}
            aria-label="Kompaktowość main busa"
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
      <p className={styles.note}>{level?.hint}</p>
    </div>
  );
}
