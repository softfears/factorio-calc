import { useMemo } from 'react';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import type { Machine } from '../../types/gameData';
import type { ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber, formatPower, formatRate, formatSignedPercent, plural } from '../../utils/format';
import { chosenMachine, equipAll, machinesOf, MINING, planWithoutModules, recipesWithOwnSetup, SMELTING, summarizeSmelting, type SmeltingSummary } from '../../utils/smelting';
import { ErrorBanner } from '../calculation/Messages';
import { SetupEditor } from '../equipment/SetupEditor';
import styles from './smelting.module.css';

const slotsText = ({ moduleSlots = 0 }: Machine) =>
  moduleSlots === 0 ? 'bez gniazd na moduły' : `${moduleSlots} ${plural(moduleSlots, 'gniazdo', 'gniazda', 'gniazd')} na moduły`;

interface EquipmentProps {
  title: string;
  note: string;
  category: string;
  hidesBeacons?: boolean;
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
}

/** One machine and one set of modules for every recipe of the category. */
export function Equipment({ title, note, category, hidesBeacons, plan, onChange }: EquipmentProps) {
  const index = useGameIndex();
  const chosen = chosenMachine(plan, index, category);
  const replaced = recipesWithOwnSetup(plan, index, category);
  if (!chosen) return null;
  const setup = plan.machineSetups[chosen.id] ?? {};
  return (
    <section className={styles.equipment} aria-label={title}>
      <h4>{title}</h4>
      <div className={styles.machines}>
        {machinesOf(plan, index, category).map((machine) => (
          <button
            key={machine.id}
            type="button"
            className={styles.machine}
            aria-pressed={machine.id === chosen.id}
            onClick={() => onChange(equipAll(plan, index, category, machine.id, plan.machineSetups[machine.id]))}
          >
            <MachineIcon id={machine.id} size={28} />
            <span>
              <b>{machine.name}</b>
              <span>{slotsText(machine)}</span>
            </span>
          </button>
        ))}
      </div>
      {(chosen.moduleSlots ?? 0) > 0 && <p className={styles.note}>{note}</p>}
      <SetupEditor
        key={chosen.id}
        machine={chosen}
        own={setup}
        effective={setup}
        hidesBeacons={hidesBeacons}
        moduleLevel={plan.modules?.tier}
        onChange={(next) => onChange(equipAll(plan, index, category, chosen.id, next))}
      />
      {replaced.length > 0 && (
        <p className={styles.note}>
          Własne wyposażenie z kalkulatora mają: {replaced.map((id) => index.recipeName(id)).join(', ')}. Zmiana tutaj je zastąpi.
        </p>
      )}
    </section>
  );
}

/** What the value was without modules, when they change it. */
function Before({ now, before, format }: { now: number; before?: number; format: (value: number) => string }) {
  if (before === undefined || format(before) === format(now)) return null;
  return <span className={styles.before}>bez modułów {format(before)}</span>;
}

interface SummaryProps {
  now: SmeltingSummary;
  before?: SmeltingSummary;
}

interface TotalsProps extends SummaryProps {
  hasFurnaces: boolean;
}

/** Drills of the whole factory, and its furnaces unless they are built separately. */
function Totals({ now, before, hasFurnaces }: TotalsProps) {
  const { example } = now;
  const furnacePower = ({ furnaceFuelWatts, furnaceWatts }: SmeltingSummary) => furnaceFuelWatts || furnaceWatts;
  const furnaces = [
    { label: 'Piece', value: (summary: SmeltingSummary) => summary.furnaces, format: formatInteger },
    { label: now.furnaceFuelWatts > 0 ? 'Paliwo pieców' : 'Prąd pieców', value: furnacePower, format: formatPower },
  ];
  const totals = [
    ...(hasFurnaces ? furnaces : []),
    { label: 'Koparki', value: (summary: SmeltingSummary) => summary.drills, format: formatInteger },
    { label: 'Prąd koparek', value: (summary: SmeltingSummary) => summary.drillWatts, format: formatPower },
  ];
  return (
    <>
      <dl className={styles.totals}>
        {totals.map(({ label, value, format }) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>{format(value(now))}</dd>
            <Before now={value(now)} before={before && value(before)} format={format} />
          </div>
        ))}
      </dl>
      {hasFurnaces && <p className={styles.note}>To najmniejsza liczba pieców, która wystarcza do celów. Przy rysowaniu program może dołożyć kilka na zapas.</p>}
      {hasFurnaces && example && (
        <p className={styles.note}>
          Jeden piec: szybkość {formatNumber(example.speed)}×, produktywność {formatSignedPercent(example.productivity)}, zużycie energii{' '}
          {formatSignedPercent(example.consumptionMultiplier - 1)}
          {example.qualityChance > 0 && `, szansa na lepszą jakość ${formatSignedPercent(example.qualityChance)}`}
        </p>
      )}
    </>
  );
}

/** Drills for every resource of the factory, fuel included. */
function Mining({ now, before }: SummaryProps) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  if (now.mined.length === 0) return null;
  return (
    <table className={styles.mined}>
      <thead>
        <tr>
          <th>Wydobycie dla całej fabryki</th>
          <th>Ile trzeba</th>
          <th>Koparki</th>
          <th>Teoretycznie</th>
        </tr>
      </thead>
      <tbody>
        {now.mined.map(({ itemId, perSecond, drills, drillsRequired }) => {
          const old = before?.mined.find((entry) => entry.itemId === itemId);
          const rate = (value: number) => formatRate(value, unitOf(itemId));
          return (
            <tr key={itemId}>
              <th scope="row">
                <span className={styles.item}>
                  <ItemIcon id={itemId} size={22} />
                  {index.itemName(itemId)}
                </span>
              </th>
              <td>
                {rate(perSecond)}
                <Before now={perSecond} before={old?.perSecond} format={rate} />
              </td>
              <td>
                <b>{formatInteger(drills)}</b>
                <Before now={drills} before={old?.drills} format={formatInteger} />
              </td>
              <td>{formatNumber(drillsRequired)}</td>
            </tr>
          );
        })}
      </tbody>
    </table>
  );
}

interface SmeltingEquipmentProps {
  /** The complete factory, with smelting and mining. */
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
}

/** Equipment of all drills at once, and of all furnaces when they are part of the factory, with the numbers that follow from it. */
export function SmeltingEquipment({ plan, onChange }: SmeltingEquipmentProps) {
  const index = useGameIndex();
  const hasFurnaces = plan.smelting !== 'SEPARATE';
  const { result, error, isUpdating, isPlanned } = useCalculationOf(plan);
  /** Kept between renders, because a new plan would be calculated again and again. */
  const empty = useMemo(() => planWithoutModules(plan, index), [plan, index]);
  const { result: emptyResult } = useCalculationOf(empty ?? plan);
  const now = result && !error ? summarizeSmelting(result, index) : undefined;
  const before = empty && emptyResult && summarizeSmelting(emptyResult, index);
  return (
    <div className={styles.editor}>
      <div className={cx(styles.summary, isUpdating && styles.updating)} aria-live="polite">
        {error && <ErrorBanner error={error} />}
        {!isPlanned && <p className={styles.note}>Wybierz, co ma powstawać, a zobaczysz liczbę {hasFurnaces ? 'pieców i koparek' : 'koparek'}.</p>}
        {now && <Totals now={now} before={before} hasFurnaces={hasFurnaces} />}
      </div>
      <div className={styles.columns}>
        {/* Furnaces have fewer settings than drills, so the table fills the room under them. */}
        <div className={styles.column}>
          {hasFurnaces && (
            <Equipment
              title="Piece"
              note="Wybór dotyczy każdego pieca. Lepsza jakość pieca zwiększa szybkość, a liczba gniazd się nie zmienia."
              category={SMELTING}
              {...{ plan, onChange }}
            />
          )}
          {now && <Mining now={now} before={before} />}
        </div>
        <Equipment
          title="Koparki"
          note="Wybór dotyczy każdej koparki. Lepsza jakość koparki wolniej wyczerpuje złoże, ale nie przyspiesza wydobycia."
          category={MINING}
          {...{ plan, onChange }}
        />
      </div>
    </div>
  );
}
