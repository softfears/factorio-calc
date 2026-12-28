import { Field, Segmented } from '../../components/fields';
import type { BusSide } from '../../types/plan';
import { busSideOf } from '../../utils/bus';
import styles from './planner.module.css';

const OPTIONS: { value: BusSide; label: string }[] = [
  { value: 'BOTH', label: 'Po obu stronach' },
  { value: 'LEFT', label: 'Po lewej' },
  { value: 'RIGHT', label: 'Po prawej' },
];

const HINTS: Record<BusSide, string> = {
  BOTH: 'Bloki dzielą się na obie strony, więc main bus jest zwykle krótszy o jedną trzecią do połowy.',
  LEFT: 'Prawa strona zostaje wolna, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.',
  RIGHT: 'Lewa strona zostaje wolna, na przykład na dojazd albo rozbudowę. Main bus jest dłuższy.',
};

interface BusSidePickerProps {
  side: BusSide | undefined;
  onChange: (side: BusSide) => void;
}

/** On which side of the main bus the production blocks stand. */
export function BusSidePicker({ side, onChange }: BusSidePickerProps) {
  const chosen = busSideOf(side);
  return (
    <div className={styles.busSide}>
      <Field label="Gdzie mają stać bloki produkcji">
        <Segmented label="Gdzie mają stać bloki produkcji" value={chosen} options={OPTIONS} onChange={onChange} />
      </Field>
      <p className={styles.note}>{HINTS[chosen]}</p>
    </div>
  );
}
