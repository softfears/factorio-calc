import { Check } from 'lucide-react';
import { Button } from '../../components/Button';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { formatNumber } from '../../utils/format';
import type { SciencePack } from '../../utils/sciencePacks';
import styles from './planner.module.css';

interface PackPickerProps {
  /** From the lowest tier to the highest. */
  packs: SciencePack[];
  chosen: ReadonlySet<string>;
  onChange: (chosen: ReadonlySet<string>) => void;
  /** Packs per minute that the player has already, by item. A pack that is not there is still locked in the game. */
  have?: ReadonlyMap<string, number>;
}

function amountOf(perMinute: number | undefined): string {
  if (perMinute === undefined) return 'nieodkryty';
  return perMinute > 0 ? `masz ${formatNumber(Math.round(perMinute * 10) / 10)}/min` : 'jeszcze nie masz';
}

/** Any combination of the science packs that can be made on a planet. */
export function PackPicker({ packs, chosen, onChange, have }: PackPickerProps) {
  const index = useGameIndex();
  const toggle = (itemId: string) => onChange(new Set(chosen.has(itemId) ? [...chosen].filter((id) => id !== itemId) : [...chosen, itemId]));
  const hasAll = packs.every(({ itemId }) => chosen.has(itemId));
  return (
    <div className={styles.packPicker}>
      <div className={styles.packHead}>
        <span>{have ? 'Kliknij pakiety, które chcesz mieć po rozbudowie. Pod spodem widać, ile daje baza teraz.' : 'Kliknij pakiety, które ma robić ta fabryka. Od lewej: od najniższego tieru do najwyższego.'}</span>
        {packs.length > 1 && (
          <Button variant="ghost" onClick={() => onChange(new Set(hasAll ? [] : packs.map(({ itemId }) => itemId)))}>
            {hasAll ? 'Wyczyść' : 'Wszystkie'}
          </Button>
        )}
      </div>
      <div className={styles.packs} role="group" aria-label="Pakiety nauki">
        {packs.map(({ itemId, name }) => (
          <button key={itemId} type="button" className={styles.pack} aria-pressed={chosen.has(itemId)} title={index.itemName(itemId)} onClick={() => toggle(itemId)}>
            {chosen.has(itemId) && <Check className={styles.packCheck} size={16} aria-hidden />}
            <ItemIcon id={itemId} size={40} />
            <b>{name}</b>
            {have && <small>{amountOf(have.get(itemId))}</small>}
          </button>
        ))}
      </div>
    </div>
  );
}
