import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { inserterTiers } from '../../utils/buildingParts';
import belts from '../logistics/BeltPicker.module.css';
import styles from './planner.module.css';

interface InserterPickerProps {
  inserterId?: string;
  onChange: (inserterId: string) => void;
}

/** The best inserters that the player has. Nothing is marked until the user decides. */
export function InserterPicker({ inserterId, onChange }: InserterPickerProps) {
  const index = useGameIndex();
  return (
    <>
      <div className={belts.belts} role="group" aria-label="Najlepsze podajniki, jakie masz">
        {inserterTiers(index).map(({ id, name }) => (
          <button key={id} type="button" className={belts.belt} aria-pressed={id === inserterId} onClick={() => onChange(id)}>
            <ItemIcon id={id} size={28} />
            <b>{name}</b>
          </button>
        ))}
      </div>
      <p className={styles.note}>Program stawia zwykłe podajniki, a szybszych używa tylko tam, gdzie zwykłe nie nadążą. Lepszych niż zaznaczone nie użyje. Long-handed inserter jest dostępny od początku gry, więc może pojawić się zawsze.</p>
    </>
  );
}
