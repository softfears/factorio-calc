import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { beltTiers } from '../../utils/belts';
import { formatRate } from '../../utils/format';
import styles from './BeltPicker.module.css';

interface BeltPickerProps {
  /** Nothing is marked without it, as when several tiers are in use. */
  beltId?: string;
  isBusy?: boolean;
  onChange: (beltId: string) => void;
}

/** Belt tiers of the game with their throughput. */
export function BeltPicker({ beltId, isBusy = false, onChange }: BeltPickerProps) {
  const { dataset } = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  return (
    <div className={styles.belts} role="group" aria-label="Rodzaj taśm">
      {beltTiers(dataset.belts).map(({ id, name, itemsPerSecond }) => (
        <button key={id} type="button" className={styles.belt} aria-pressed={id === beltId} disabled={isBusy} onClick={() => onChange(id)}>
          <ItemIcon id={id} size={28} />
          <span>
            <b>{name}</b>
            <span>{formatRate(itemsPerSecond, unit)}</span>
          </span>
        </button>
      ))}
    </div>
  );
}
