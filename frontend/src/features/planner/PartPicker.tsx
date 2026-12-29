import { Button } from '../../components/Button';
import { Field, NumberField } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import { mostInChest, type PartGroup, type PartStock } from '../../utils/buildingParts';
import { cx } from '../../utils/classNames';
import { formatInteger, plural } from '../../utils/format';
import styles from './PartPicker.module.css';

interface PartPickerProps {
  groups: PartGroup[];
  parts: PartStock;
  onChange: (parts: PartStock) => void;
  minutes: number | undefined;
  onChangeMinutes: (minutes: number | undefined) => void;
  /** The factory chosen so far, whose size is shown. */
  plan: ProductionPlan;
}

/** Parts that players build with, and how many of each should wait in a chest. */
export function PartPicker({ groups, parts, onChange, minutes, onChangeMinutes, plan }: PartPickerProps) {
  const index = useGameIndex();
  const { result, isUpdating } = useCalculationOf(plan);
  const machines = result?.machines.reduce((sum, { built }) => sum + built, 0) ?? 0;
  const set = (itemId: string, stock: number | undefined) => onChange(new Map(parts).set(itemId, stock));
  const toggle = (itemId: string) => (parts.has(itemId) ? onChange(new Map([...parts].filter(([id]) => id !== itemId))) : set(itemId, undefined));
  const fillStacks = () => onChange(new Map([...parts].map(([id, stock]) => [id, stock ?? index.items.get(id)?.stackSize ?? 1])));
  const piped = (result?.items ?? []).filter(({ itemId, imported }) => imported > 0 && plan.importedItems.includes(itemId)).map(({ itemId }) => index.itemName(itemId));
  const isIncomplete = [...parts.values()].includes(undefined);
  return (
    <div className={styles.picker}>
      <p className={styles.lead}>Kliknij części, które ma robić ta fabryka, i wpisz, ile sztuk ma czekać w skrzyni. Pełna skrzynia zatrzymuje produkcję, więc fabryka nie zje więcej surowców, niż trzeba.</p>
      {groups.map(({ name, itemIds }) => (
        <section key={name} aria-label={name}>
          <h4>{name}</h4>
          <div className={styles.parts}>
            {itemIds.map((itemId) => (
              <div key={itemId} className={cx(styles.part, parts.has(itemId) && styles.chosen)}>
                <button type="button" aria-pressed={parts.has(itemId)} onClick={() => toggle(itemId)}>
                  <ItemIcon id={itemId} size={28} />
                  <span>{index.itemName(itemId)}</span>
                </button>
                {parts.has(itemId) && (
                  <NumberField
                    label={`${index.itemName(itemId)}: ile sztuk`}
                    value={parts.get(itemId)}
                    min={1}
                    max={mostInChest(itemId, index)}
                    integer
                    placeholder="Ile sztuk"
                    onChange={(stock) => set(itemId, stock)}
                    onClear={() => set(itemId, undefined)}
                  />
                )}
              </div>
            ))}
          </div>
        </section>
      ))}
      <div className={styles.end}>
        <Field label="W ile minut napełnić skrzynie">
          <NumberField label="W ile minut napełnić skrzynie" value={minutes} min={1} max={10_000} placeholder="Wpisz minuty" onChange={onChangeMinutes} onClear={() => onChangeMinutes(undefined)} />
        </Field>
        {isIncomplete && (
          <Button variant="ghost" onClick={fillStacks}>
            Wpisz po jednym stosie
          </Button>
        )}
      </div>
      <p className={cx(styles.note, isUpdating && styles.updating)} aria-live="polite">
        {result && plan.targets.length > 0
          ? `Ta fabryka ma ${formatInteger(machines)} ${plural(machines, 'maszynę', 'maszyny', 'maszyn')} razem z piecami i koparkami. Im więcej minut, tym mniejsza i tańsza.`
          : 'Im więcej minut, tym mniejsza i tańsza fabryka.'}
      </p>
      {piped.length > 0 && (
        <p className={styles.note}>
          Do tych części potrzebujesz rurociągu z rafinerii: {piped.join(' i ')}. Rafinerii tu nie ma, bo przy pełnych skrzyniach stanęłaby na nadmiarze innych produktów ropy.
        </p>
      )}
    </div>
  );
}
