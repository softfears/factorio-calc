import { Field, Segmented } from '../../components/fields';
import type { BusDirection, BusSide } from '../../types/plan';
import { busDirectionOf, busSideOf } from '../../utils/bus';
import styles from './planner.module.css';

/** A bus that runs to the right is one that runs down, turned to the left, so its left side is below it. */
const SIDES: Record<BusDirection, Record<BusSide, { label: string; hint: string }>> = {
  VERTICAL: {
    BOTH: { label: 'Po obu stronach', hint: 'Bloki dzielą się na obie strony, więc main bus jest zwykle krótszy o jedną trzecią do połowy.' },
    LEFT: { label: 'Po lewej', hint: 'Prawa strona zostaje wolna, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.' },
    RIGHT: { label: 'Po prawej', hint: 'Lewa strona zostaje wolna, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.' },
  },
  HORIZONTAL: {
    BOTH: { label: 'Nad i pod busem', hint: 'Bloki dzielą się na obie strony, więc main bus jest zwykle krótszy o jedną trzecią do połowy.' },
    LEFT: { label: 'Pod busem', hint: 'Miejsce nad busem zostaje wolne, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.' },
    RIGHT: { label: 'Nad busem', hint: 'Miejsce pod busem zostaje wolne, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.' },
  },
};

interface BusSidePickerProps {
  side: BusSide | undefined;
  direction: BusDirection | undefined;
  onChange: (side: BusSide) => void;
}

/** On which side of the main bus the production blocks stand. */
export function BusSidePicker({ side, direction, onChange }: BusSidePickerProps) {
  const chosen = busSideOf(side);
  const sides = SIDES[busDirectionOf(direction)];
  return (
    <div className={styles.busSide}>
      <Field label="Gdzie mają stać bloki produkcji">
        <Segmented label="Gdzie mają stać bloki produkcji" value={chosen} options={(['BOTH', 'LEFT', 'RIGHT'] as const).map((value) => ({ value, label: sides[value].label }))} onChange={onChange} />
      </Field>
      <p className={styles.note}>{sides[chosen].hint}</p>
    </div>
  );
}
