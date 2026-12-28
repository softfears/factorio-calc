import { Ban } from 'lucide-react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { flooringOf, flooringsFor } from '../../utils/floorings';
import styles from '../logistics/BeltPicker.module.css';

/** Everyday names, because the game's own ones differ only slightly. */
const POLISH_NAMES: Record<string, string> = {
  'stone-brick': 'cegły',
  concrete: 'beton',
  'hazard-concrete': 'beton w pasy',
  'refined-concrete': 'ulepszony beton',
  'refined-hazard-concrete': 'ulepszony beton w pasy',
};
const ICON = 28;

interface FlooringPickerProps {
  plan: ProductionPlan;
  /** The user has not chosen yet, so going without is not marked either. */
  isUndecided?: boolean;
  onChange: (flooringId: string | undefined) => void;
}

/** What covers the ground under the factory, with how much faster the player walks on it. */
export function FlooringPicker({ plan, isUndecided = false, onChange }: FlooringPickerProps) {
  const index = useGameIndex();
  const chosen = flooringOf(plan, index)?.id;
  return (
    <div className={cx(styles.belts, styles.floorings)} role="group" aria-label="Podłoże pod fabryką">
      <button type="button" className={styles.belt} aria-pressed={chosen === undefined && !isUndecided} onClick={() => onChange(undefined)}>
        <Ban size={ICON} aria-hidden />
        <span>
          <b>Bez podłoża</b>
          <span>zwykła prędkość postaci</span>
        </span>
      </button>
      {flooringsFor(plan, index).map(({ id, name, walkingSpeed }) => (
        <button key={id} type="button" className={styles.belt} aria-pressed={id === chosen} onClick={() => onChange(id)}>
          <ItemIcon id={id} size={ICON} />
          <span>
            <b>{name}</b>
            <span>
              {POLISH_NAMES[id] && (
                <>
                  {POLISH_NAMES[id]}
                  <br />
                </>
              )}
              prędkość postaci +{Math.round((walkingSpeed - 1) * 100)}%
            </span>
          </span>
        </button>
      ))}
    </div>
  );
}
