import { Field, Segmented } from '../../components/fields';
import type { BusDirection, Smelting } from '../../types/plan';
import { busDirectionOf } from '../../utils/bus';
import { runsBackwards } from '../../utils/smeltingGroup';
import styles from './planner.module.css';

interface Way {
  label: string;
  hint: string;
}

/** The second one is for a main bus that begins at furnaces to the right or below. */
const WAYS: Record<BusDirection, [forwards: Way, backwards: Way]> = {
  VERTICAL: [
    { label: 'Pionowo, z góry na dół', hint: 'W grze surowce wchodzą u góry, a gotowe rzeczy wychodzą na dole. Fabryka jest wąska i wysoka.' },
    { label: 'Pionowo, z dołu do góry', hint: 'W grze surowce wchodzą na dole, od strony pieców, a gotowe rzeczy wychodzą u góry. Fabryka jest wąska i wysoka.' },
  ],
  HORIZONTAL: [
    { label: 'Poziomo, od lewej do prawej', hint: 'W grze surowce wchodzą z lewej, a gotowe rzeczy wychodzą z prawej. Fabryka jest niska i szeroka.' },
    { label: 'Poziomo, od prawej do lewej', hint: 'W grze surowce wchodzą z prawej, od strony pieców, a gotowe rzeczy wychodzą z lewej. Fabryka jest niska i szeroka.' },
  ],
};

const wayOf = (direction: BusDirection, smelting: Smelting | undefined) => WAYS[direction][runsBackwards(smelting, direction) ? 1 : 0];

interface BusDirectionPickerProps {
  direction: BusDirection | undefined;
  smelting: Smelting | undefined;
  onChange: (direction: BusDirection) => void;
}

/** Which way the main bus runs in the game. */
export function BusDirectionPicker({ direction, smelting, onChange }: BusDirectionPickerProps) {
  const chosen = busDirectionOf(direction);
  const options = (['VERTICAL', 'HORIZONTAL'] as const).map((value) => ({ value, label: wayOf(value, smelting).label }));
  return (
    <div className={styles.busSide}>
      <Field label="W którą stronę ma biec main bus">
        <Segmented label="W którą stronę ma biec main bus" value={chosen} options={options} onChange={onChange} />
      </Field>
      <p className={styles.note}>{wayOf(chosen, smelting).hint}</p>
    </div>
  );
}
