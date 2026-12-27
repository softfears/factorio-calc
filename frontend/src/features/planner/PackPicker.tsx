import { Check } from 'lucide-react';
import { Button } from '../../components/Button';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { SciencePack } from '../../utils/sciencePacks';
import styles from './planner.module.css';

interface PackPickerProps {
  /** From the lowest tier to the highest. */
  packs: SciencePack[];
  chosen: ReadonlySet<string>;
  onChange: (chosen: ReadonlySet<string>) => void;
}

/** Any combination of the science packs that can be made on a planet. */
export function PackPicker({ packs, chosen, onChange }: PackPickerProps) {
  const index = useGameIndex();
  const toggle = (itemId: string) => onChange(new Set(chosen.has(itemId) ? [...chosen].filter((id) => id !== itemId) : [...chosen, itemId]));
  const hasAll = packs.every(({ itemId }) => chosen.has(itemId));
  return (
    <div className={styles.packPicker}>
      <div className={styles.packHead}>
        <span>Kliknij pakiety, które ma robić ta fabryka. Od lewej: od najniższego tieru do najwyższego.</span>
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
          </button>
        ))}
      </div>
    </div>
  );
}
