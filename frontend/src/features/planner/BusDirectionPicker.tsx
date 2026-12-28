import { Field, Segmented } from '../../components/fields';
import type { BusDirection } from '../../types/plan';
import { busDirectionOf } from '../../utils/bus';
import styles from './planner.module.css';

const OPTIONS: { value: BusDirection; label: string }[] = [
  { value: 'VERTICAL', label: 'Pionowo, z góry na dół' },
  { value: 'HORIZONTAL', label: 'Poziomo, od lewej do prawej' },
];

const HINTS: Record<BusDirection, string> = {
  VERTICAL: 'W grze surowce wchodzą u góry, a gotowe rzeczy wychodzą na dole. Fabryka jest wąska i wysoka.',
  HORIZONTAL: 'W grze surowce wchodzą z lewej, a gotowe rzeczy wychodzą z prawej. Fabryka jest niska i szeroka.',
};

interface BusDirectionPickerProps {
  direction: BusDirection | undefined;
  onChange: (direction: BusDirection) => void;
}

/** Which way the main bus runs in the game. */
export function BusDirectionPicker({ direction, onChange }: BusDirectionPickerProps) {
  const chosen = busDirectionOf(direction);
  return (
    <div className={styles.busSide}>
      <Field label="W którą stronę ma biec main bus">
        <Segmented label="W którą stronę ma biec main bus" value={chosen} options={OPTIONS} onChange={onChange} />
      </Field>
      <p className={styles.note}>{HINTS[chosen]}</p>
    </div>
  );
}
