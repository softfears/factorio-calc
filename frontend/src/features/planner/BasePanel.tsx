import { Hammer, Warehouse } from 'lucide-react';
import { ItemIcon } from '../../components/GameIcon';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import type { BaseSummary } from '../../types/world';
import type { Extension } from '../../utils/extension';
import { formatInteger, formatNumber, toUnit } from '../../utils/format';
import styles from './BasePanel.module.css';

export type BaseUse = 'EXTEND' | 'REBUILD';

const USES = [
  { value: 'EXTEND' as const, icon: Hammer, name: 'Zostaw bazę i dobuduj', hint: 'Baza zostaje, jak jest. Nowa fabryka stanie obok i zrobi tylko to, czego brakuje.' },
  { value: 'REBUILD' as const, icon: Warehouse, name: 'Zbuduj wszystko od nowa', hint: 'Powstanie cała fabryka na podaną ilość, bez liczenia na obecną. Starą rozbierzesz, kiedy zechcesz.' },
];

/** Whether the factory adds to the player's base or takes its place. */
export function BasePanel({ use, onChange }: { use: BaseUse; onChange: (use: BaseUse) => void }) {
  return (
    <section className={styles.panel} aria-label="Twoja baza">
      <h3>Co zrobić z obecną bazą</h3>
      <div className={styles.uses} role="group" aria-label="Co zrobić z obecną bazą">
        {USES.map(({ value, icon: Icon, name, hint }) => (
          <button key={value} type="button" className={styles.use} aria-pressed={value === use} onClick={() => onChange(value)}>
            <Icon size={22} aria-hidden />
            <span>
              <b>{name}</b>
              <span>{hint}</span>
            </span>
          </button>
        ))}
      </div>
    </section>
  );
}

interface ExtensionSummaryProps {
  extension: Extension;
  base: BaseSummary;
  /** Packs per minute that all present laboratories use up. */
  canUse: number;
  spm: number | undefined;
  hasPacks: boolean;
  hasLabs: boolean | undefined;
}

/** What the new factory adds, in words. */
export function ExtensionSummary({ extension: { targets, made, imports, laboratories }, base, canUse, spm, hasPacks, hasLabs }: ExtensionSummaryProps) {
  const index = useGameIndex();
  if (spm === undefined || !hasPacks) return null;
  const lacksLabs = spm > canUse * 1.05;
  if (targets.length === 0) {
    const ways = lacksLabs && !hasLabs ? 'Wybierz inny pakiet, wpisz większą liczbę albo dodaj niżej laboratoria.' : 'Wybierz inny pakiet albo wpisz większą liczbę.';
    return <p className={styles.enough}>Baza daje już tyle tych pakietów. {ways}</p>;
  }
  return (
    <div className={styles.summary}>
      {made.length > 0 ? (
        <>
          <p>Nowa fabryka zrobi na minutę:</p>
          <ul className={styles.items}>
            {made.map(({ itemId, perMinute }) => (
              <li key={itemId}>
                <ItemIcon id={itemId} size={24} /> {formatNumber(perMinute)} <span>{index.itemName(itemId)}</span>
              </li>
            ))}
          </ul>
        </>
      ) : (
        <p>Tyle pakietów baza już robi, brakuje tylko laboratoriów.</p>
      )}
      {hasLabs && (
        <p>
          Nowe laboratoria zużyją po {formatNumber(laboratories)} każdego pakietu na minutę.
          {imports.length > 0 && ` Doprowadzisz do nich taśmą z bazy: ${imports.map((id) => index.itemName(id)).join(', ')}.`}
          {targets.length > 1 && ' Reszta pakietów wyjdzie z fabryki osobnymi taśmami, dla laboratoriów w bazie.'}
        </p>
      )}
      {!hasLabs && lacksLabs && (
        <p>
          {canUse === 0
            ? 'Baza nie ma laboratoriów. Dodaj je niżej, żeby zużyć te pakiety.'
            : `Laboratoria w bazie (${formatInteger(base.laboratories)}) zużyją przy obecnym badaniu około ${formatNumber(Math.round(canUse))} pakietów na minutę. Żeby wykorzystać ${formatNumber(spm)}, dodaj niżej nowe.`}
        </p>
      )}
    </div>
  );
}

interface SparePickerProps {
  base: BaseSummary;
  /** The factory without anything from the base. */
  plan: ProductionPlan;
  chosen: ReadonlySet<string>;
  onChange: (chosen: ReadonlySet<string>) => void;
}

/** Intermediates that the base could make more of, which the new factory can take instead of making its own. */
export function SparePicker({ base, plan, chosen, onChange }: SparePickerProps) {
  const index = useGameIndex();
  const { result } = useCalculationOf(plan);
  const needed = new Map(result?.items.map(({ itemId, consumed }) => [itemId, toUnit(consumed, 'PER_MINUTE')]));
  const offers = base.spare.filter(({ itemId }) => (needed.get(itemId) ?? 0) > 0);
  if (offers.length === 0) return null;
  const toggle = (itemId: string) => onChange(new Set(chosen.has(itemId) ? [...chosen].filter((id) => id !== itemId) : [...chosen, itemId]));
  return (
    <section className={styles.spare}>
      <h3>Co wziąć z bazy</h3>
      <p>Te maszyny stoją teraz z pełnym wyjściem, więc mogą robić więcej. Zaznacz, co doprowadzisz taśmą z bazy. Reszta powstanie w nowej fabryce.</p>
      <div className={styles.offers} role="group" aria-label="Co wziąć z bazy">
        {offers.map(({ itemId, perMinute }) => {
          const need = needed.get(itemId) ?? 0;
          return (
            <button key={itemId} type="button" className={styles.offer} aria-pressed={chosen.has(itemId)} onClick={() => toggle(itemId)}>
              <ItemIcon id={itemId} size={28} />
              <span>
                <b>{index.itemName(itemId)}</b>
                <span className={need > perMinute * 1.01 ? styles.short : undefined}>
                  zapas {formatNumber(Math.round(perMinute))}/min, potrzeba {formatNumber(Math.ceil(need))}
                  {need > perMinute * 1.01 && ': za mało'}
                </span>
              </span>
            </button>
          );
        })}
      </div>
    </section>
  );
}
