import { Segmented } from '../../components/fields';
import type { ProductionPlan } from '../../types/plan';
import type { PartGroup, PartRates, PartStock } from '../../utils/buildingParts';
import { PartPicker } from './PartPicker';
import styles from './planner.module.css';

interface PartsLinePickerProps {
  /** Nothing until the user decides. */
  isOn: boolean | undefined;
  onToggle: (isOn: boolean) => void;
  groups: PartGroup[];
  parts: PartStock;
  onChange: (parts: PartStock) => void;
  rates: PartRates;
  onChangeRates: (rates: PartRates) => void;
  /** Of the line alone. */
  plan: ProductionPlan;
}

const OPTIONS = [
  { value: 'NO', label: 'Bez linii części' },
  { value: 'YES', label: 'Z linią części' },
];

/** Whether a separate line beside the factory makes parts for the player to take. */
export function PartsLinePicker({ isOn, onToggle, ...picker }: PartsLinePickerProps) {
  return (
    <>
      <Segmented label="Linia części obok fabryki" value={isOn === undefined ? '' : isOn ? 'YES' : 'NO'} options={OPTIONS} onChange={(value) => onToggle(value === 'YES')} />
      <p className={styles.note}>
        Osobna linia obok fabryki robi podajniki, maszyny montażowe, rury, taśmy, splittery i inne części do skrzyń. Podchodzisz i bierzesz. Ma własne wejścia i piece, więc nie zabiera nic fabryce, a jej pełne skrzynie niczego
        nie zatrzymają.
      </p>
      {isOn && <PartPicker {...picker} />}
    </>
  );
}
