import { Button } from '../../components/Button';
import { Field, NumberField, Segmented } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useCalculationsOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import { mostInChest, type PartGroup, type PartRates, type PartStock } from '../../utils/buildingParts';
import { cx } from '../../utils/classNames';
import { formatInteger, formatRate, plural } from '../../utils/format';
import styles from './PartPicker.module.css';

interface PartPickerProps {
  groups: PartGroup[];
  parts: PartStock;
  onChange: (parts: PartStock) => void;
  /** The time in which a factory of parts fills its chests. */
  minutes?: number;
  onChangeMinutes?: (minutes: number | undefined) => void;
  /** Instead of the time: how fast a line beside a factory makes each part. */
  rates?: PartRates;
  onChangeRates?: (rates: PartRates) => void;
  /** What is built for the parts chosen so far: one factory, or all sections of a line. */
  plans: ProductionPlan[];
}

const UNITS = [
  { value: 'PER_MINUTE' as const, label: 'na minutę' },
  { value: 'PER_SECOND' as const, label: 'na sekundę' },
];

/** Parts that players build with, and how many of each should wait in a chest. */
export function PartPicker({ groups, parts, onChange, minutes, onChangeMinutes, rates, onChangeRates, plans }: PartPickerProps) {
  const index = useGameIndex();
  const { results, isUpdating } = useCalculationsOf(plans);
  const machines = results.flatMap((result) => result.machines).reduce((sum, { built }) => sum + built, 0);
  const set = (itemId: string, stock: number | undefined) => onChange(new Map(parts).set(itemId, stock));
  const toggle = (itemId: string) => (parts.has(itemId) ? onChange(new Map([...parts].filter(([id]) => id !== itemId))) : set(itemId, undefined));
  const perUnit = rates?.unit === 'PER_SECOND' ? 'Na sekundę' : 'Na minutę';
  const setRate = (itemId: string, amount: number | undefined) => rates && onChangeRates?.({ ...rates, amounts: new Map(rates.amounts).set(itemId, amount) });
  const madeOf = (itemId: string) => (parts.has(itemId) ? results.flatMap(({ items }) => items).find((item) => item.itemId === itemId && item.demanded > 0)?.demanded : undefined);
  const fillStacks = () => onChange(new Map([...parts].map(([id, stock]) => [id, stock ?? index.items.get(id)?.stackSize ?? 1])));
  const piped = [...new Set(results.flatMap(({ items }) => items).flatMap(({ itemId, imported }) => (imported > 0 && plans.some(({ importedItems }) => importedItems.includes(itemId)) ? [index.itemName(itemId)] : [])))];
  const isIncomplete = [...parts.values()].includes(undefined);
  return (
    <div className={styles.picker}>
      <p className={styles.lead}>
        {rates
          ? 'Kliknij części i wpisz, jak szybko mają powstawać. Maszyny pracują bez przerwy, więc może wyjść więcej, i to zobaczysz pod spodem. „W skrzyni” to limit zapasu: gdy skrzynia się zapełni, produkcja tej części czeka, aż coś zabierzesz. Puste pole znaczy, że zapełni się cała skrzynia.'
          : 'Kliknij części, które ma robić ta fabryka, i wpisz, ile sztuk ma czekać w skrzyni. Pełna skrzynia zatrzymuje produkcję, więc nic nie powstaje ponad to.'}
      </p>
      {rates && onChangeRates && (
        <div className={styles.end}>
          <Field label="Ile sztuk ma powstawać">
            <Segmented label="Ile sztuk ma powstawać" value={rates.unit} options={UNITS} onChange={(unit) => onChangeRates({ ...rates, unit })} />
          </Field>
        </div>
      )}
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
                  {parts.has(itemId) && rates && (
                    <label className={styles.amount}>
                      <span>{perUnit}</span>
                      <NumberField
                        label={`${index.itemName(itemId)}: ile ${perUnit.toLowerCase()}`}
                        value={rates.amounts.get(itemId)}
                        min={0.001}
                        max={100_000}
                        placeholder="Wpisz"
                        onChange={(amount) => setRate(itemId, amount)}
                        onClear={() => setRate(itemId, undefined)}
                      />
                    </label>
                  )}
                  {parts.has(itemId) && (
                    <label className={styles.amount}>
                      <span>W skrzyni</span>
                      <NumberField
                        label={`${index.itemName(itemId)}: ile sztuk w skrzyni`}
                        value={parts.get(itemId)}
                        min={1}
                        max={mostInChest(itemId, index)}
                        integer
                        placeholder={rates ? 'pełna' : 'Ile sztuk'}
                        onChange={(stock) => set(itemId, stock)}
                        onClear={() => set(itemId, undefined)}
                      />
                    </label>
                  )}
                  {rates?.amounts.get(itemId) !== undefined && madeOf(itemId) !== undefined && (
                    <p className={cx(styles.made, isUpdating && styles.updating)}>Wyjdzie {formatRate(madeOf(itemId) ?? 0, rates.unit)}</p>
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
            {rates ? 'W skrzyniach po jednym stosie' : 'Wpisz po jednym stosie'}
          </Button>
        )}
      </div>
      {rates ? (
        <LineNumbers plans={plans} rates={rates} />
      ) : (
        <p className={cx(styles.note, isUpdating && styles.updating)} aria-live="polite">
          {results.length > 0 && parts.size > 0
            ? `Ta fabryka potrzebuje co najmniej ${formatInteger(machines)} ${plural(machines, 'maszyny', 'maszyn', 'maszyn')} razem z piecami i koparkami. Im więcej minut, tym mniejsza i tańsza.`
            : 'Im więcej minut, tym mniejsza i tańsza fabryka.'}
        </p>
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
function LineNumbers({ plans, rates }: { plans: ProductionPlan[]; rates: PartRates }) {
  const index = useGameIndex();
  const { results, isUpdating } = useCalculationsOf(plans);
  if (results.length === 0) {
    return <p className={styles.note}>Program policzy tyle pieców i półproduktów, żeby maszyny części nigdy na nie nie czekały.</p>;
  }
  const machines = results.flatMap((result) => result.machines).reduce((sum, { built }) => sum + built, 0);
  const raw = new Map<string, number>();
  for (const item of results.flatMap(({ items }) => items)) {
    if (item.raw && item.imported + item.produced > 0) raw.set(item.itemId, (raw.get(item.itemId) ?? 0) + item.imported + item.produced);
  }
  const limited = results.flatMap(({ items, steps }) =>
    items.flatMap(({ itemId, demanded }) => {
      const step = demanded > 0 ? steps.find(({ outputs }) => outputs.some((output) => output.itemId === itemId)) : undefined;
      return step && step.utilization < NONSTOP ? [`${index.itemName(itemId)} ${Math.round(step.utilization * 100)}%`] : [];
    }),
  );
  return (
    <div className={cx(styles.line, isUpdating && styles.updating)} aria-live="polite">
      <p className={styles.note}>
        {results.length > 1 && `To jeden blok z ${results.length} sekcjami, po jednej na każdy rodzaj części. `}
        Ta linia potrzebuje co najmniej {formatInteger(machines)} {plural(machines, 'maszyny', 'maszyn', 'maszyn')} razem z piecami i koparkami. Doprowadź do niej osobno:{' '}
        {[...raw].map(([itemId, perSecond]) => `${index.itemName(itemId)} ${formatRate(perSecond, rates.unit)}`).join(', ')}. Program stawia całe maszyny
        i daje im pracę bez przerwy, więc części wychodzi co najmniej tyle, ile wpiszesz.
      </p>
      <p className={styles.note}>
        {limited.length === 0
          ? 'Każda maszyna części pracuje bez przerwy, dopóki w skrzyni jest miejsce.'
          : `Składników nie zabraknie, ale przy tych częściach podajniki nie nadążą ich podawać i maszyna pracuje tylko przez część czasu: ${limited.join(', ')}. Pomogą szybsze podajniki. Reszta pracuje bez przerwy, dopóki w skrzyni jest miejsce.`}
      </p>
    </div>
  );
}
