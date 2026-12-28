import { useState } from 'react';
import { Field } from '../../components/fields';
import type { BusCompactness } from '../../types/plan';
import { busCompactnessOf } from '../../utils/bus';
import styles from './planner.module.css';

/** From left to right. */
const LEVELS: { value: BusCompactness; name: string; hint: string }[] = [
  {
    value: 'LOOSE',
    name: 'Luźny',
    hint: 'Każdy blok stoi przy samym busie i ma na nim własną taśmę. Najwięcej miejsca na późniejsze zmiany.',
  },
  {
    value: 'NORMAL',
    name: 'Zwykły',
    hint: 'Bloki, które robią to samo, dzielą taśmy busa, więc jest ich mniej i są pełniejsze.',
  },
  {
    value: 'TIGHT',
    name: 'Ciasny',
    hint: 'Małe bloki stoją też jeden za drugim, więc bus jest krótszy i ma mniej pustych miejsc.',
  },
  {
    value: 'TIGHTEST',
    name: 'Najciaśniejszy',
    hint: 'Najkrótszy bus z blokami w kilku rzędach po bokach. Układanie trwa dłużej, a dostawić coś potem jest najtrudniej.',
  },
];

interface BusCompactnessSliderProps {
  compactness: BusCompactness | undefined;
  onChange: (compactness: BusCompactness) => void;
}

/** How tightly production blocks are packed around the main bus. */
export function BusCompactnessSlider({ compactness, onChange }: BusCompactnessSliderProps) {
  const chosen = LEVELS.findIndex(({ value }) => value === busCompactnessOf(compactness));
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
