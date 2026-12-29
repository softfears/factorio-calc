import { Button } from '../../components/Button';
import { Field, NumberField } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { ProductionPlan } from '../../types/plan';
import { mostInChest, type PartGroup, type PartStock } from '../../utils/buildingParts';
import { cx } from '../../utils/classNames';
import { formatInteger, formatRate, plural } from '../../utils/format';
import styles from './PartPicker.module.css';

interface PartPickerProps {
  groups: PartGroup[];
  parts: PartStock;
  onChange: (parts: PartStock) => void;
  minutes?: number;
  /** Missing for a line whose machines work without a break. */
  onChangeMinutes?: (minutes: number | undefined) => void;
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
      <p className={styles.lead}>Kliknij części, które ma robić {onChangeMinutes ? 'ta fabryka' : 'ta linia'}, i wpisz, ile sztuk ma czekać w skrzyni. Pełna skrzynia zatrzymuje produkcję, więc nic nie powstaje ponad to.</p>
      <div className={styles.groups}>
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
      </div>
      <div className={styles.end}>
        {onChangeMinutes && (
          <Field label="W ile minut napełnić skrzynie">
            <NumberField label="W ile minut napełnić skrzynie" value={minutes} min={1} max={10_000} placeholder="Wpisz minuty" onChange={onChangeMinutes} onClear={() => onChangeMinutes(undefined)} />
          </Field>
        )}
        {isIncomplete && (
          <Button variant="ghost" onClick={fillStacks}>
            Wpisz po jednym stosie
          </Button>
        )}
      </div>
      {onChangeMinutes ? (
        <p className={cx(styles.note, isUpdating && styles.updating)} aria-live="polite">
          {result && plan.targets.length > 0
            ? `Ta fabryka ma ${formatInteger(machines)} ${plural(machines, 'maszynę', 'maszyny', 'maszyn')} razem z piecami i koparkami. Im więcej minut, tym mniejsza i tańsza.`
            : 'Im więcej minut, tym mniejsza i tańsza fabryka.'}
        </p>
      ) : (
        <LineNumbers plan={plan} />
      )}
      {piped.length > 0 && (
        <p className={styles.note}>
          Do tych części potrzebujesz rurociągu z rafinerii: {piped.join(' i ')}. Rafinerii tu nie ma, bo przy pełnych skrzyniach stanęłaby na nadmiarze innych produktów ropy.
        </p>
      )}
    </div>
  );
}

/** Inserters planned with some reserve can still look a trace short. */
const NONSTOP = 0.97;

/** What a line without breaks costs, and which of its machines still stand still between deliveries. */
function LineNumbers({ plan }: { plan: ProductionPlan }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const { result, isUpdating } = useCalculationOf(plan);
  if (!result || plan.targets.length === 0) {
    return <p className={styles.note}>Program policzy tyle pieców i półproduktów, żeby maszyny części nigdy na nie nie czekały.</p>;
  }
  const stepOf = (itemId: string) => result.steps.find(({ outputs }) => outputs.some((output) => output.itemId === itemId));
  const machines = result.machines.reduce((sum, { built }) => sum + built, 0);
  const raw = result.items.filter(({ raw, imported, produced }) => raw && imported + produced > 0);
  const limited = plan.targets.flatMap(({ itemId }) => {
    const step = stepOf(itemId);
    return step && step.utilization < NONSTOP ? [`${index.itemName(itemId)} ${Math.round(step.utilization * 100)}%`] : [];
  });
  return (
    <div className={cx(styles.line, isUpdating && styles.updating)} aria-live="polite">
      <p className={styles.note}>
        Ta linia ma {formatInteger(machines)} {plural(machines, 'maszynę', 'maszyny', 'maszyn')} razem z piecami i koparkami. Doprowadź do niej osobno:{' '}
        {raw.map(({ itemId, imported, produced }) => `${index.itemName(itemId)} ${formatRate(imported + produced, unitOf(itemId))}`).join(', ')}. Jeśli to za dużo, odznacz
        najdroższe części.
      </p>
      <p className={styles.note}>
        {limited.length === 0
          ? 'Każda maszyna części pracuje bez przerwy, dopóki w skrzyni jest miejsce.'
          : `Składników nie zabraknie, ale przy tych częściach podajniki nie nadążą ich podawać i maszyna pracuje tylko przez część czasu: ${limited.join(', ')}. Pomogą szybsze podajniki. Reszta pracuje bez przerwy, dopóki w skrzyni jest miejsce.`}
      </p>
    </div>
  );
}
