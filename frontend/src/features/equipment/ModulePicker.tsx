import { useMemo } from 'react';
import { Field, Segmented } from '../../components/fields';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { CalculationResult } from '../../types/calculation';
import type { ModuleGoal, ModuleStrategy, ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { formatInteger, formatPower } from '../../utils/format';
import { MODULE_GOALS, neededModules } from '../../utils/moduleChoice';
import { ErrorBanner } from '../calculation/Messages';
import { ModuleIcon } from './ModuleIcon';
import styles from './ModulePicker.module.css';

const CATEGORIES: Record<ModuleGoal, string[]> = {
  AUTO: ['productivity', 'speed', 'efficiency', 'effectivity'],
  FEWER_MACHINES: ['speed', 'efficiency', 'effectivity'],
  LESS_POWER: ['efficiency', 'effectivity'],
  FEWER_RESOURCES: ['productivity'],
};
const TIERS = ['1', '2', '3'].map((tier) => ({ value: tier, label: `Poziom ${tier}` }));

const machinesOf = ({ machines }: CalculationResult) => machines.reduce((sum, { built }) => sum + built, 0);

interface ModulePickerProps {
  /** The complete factory with the chosen modules, if any. */
  plan: ProductionPlan;
  isUndecided: boolean;
  onChange: (modules: ModuleStrategy | undefined) => void;
}

/** Which modules the program puts into the machines, and what comes of it. */
export function ModulePicker({ plan, isUndecided, onChange }: ModulePickerProps) {
  const { dataset } = useGameIndex();
  const { modules } = plan;
  const shownTier = modules?.tier ?? 1;
  return (
    <div className={styles.picker}>
      <div className={styles.goals} role="group" aria-label="Moduły w maszynach">
        <button type="button" className={styles.goal} aria-pressed={!modules && !isUndecided} onClick={() => onChange(undefined)}>
          <span className={styles.icons} />
          <b>Bez modułów</b>
          <span>Gniazda zostają puste, chyba że sam coś do nich włożysz.</span>
        </button>
        {MODULE_GOALS.map(({ id, name, text }) => (
          <button key={id} type="button" className={styles.goal} aria-pressed={modules?.goal === id} onClick={() => onChange({ ...modules, goal: id })}>
            <span className={styles.icons}>
              {dataset.modules
                .filter(({ category, tier }) => tier === shownTier && CATEGORIES[id].includes(category))
                .map((module) => (
                  <ModuleIcon key={module.id} id={module.id} size={30} />
                ))}
            </span>
            <b>{name}</b>
            <span>{text}</span>
          </button>
        ))}
      </div>
      {modules && (
        <>
          <div className={styles.tier}>
            <Field label="Jakie moduły już masz">
              <Segmented label="Poziom modułów" value={modules.tier?.toString() ?? ''} options={TIERS} onChange={(tier) => onChange({ ...modules, tier: Number(tier) })} />
            </Field>
            <p>Poziom dotyczy całej fabryki. Moduły, które sam wybierzesz dla pieców, koparek, laboratoriów albo pojedynczej receptury, zostają, ale lepsze niż ten poziom zamienią się na ten poziom. Stone i Steel furnace oraz Assembling machine 1 nie mają gniazd.</p>
          </div>
          {modules.tier !== undefined && <Effect plan={plan} />}
        </>
      )}
    </div>
  );
}

function Effect({ plan }: { plan: ProductionPlan }) {
  /** Kept between renders, because a new plan would be calculated again and again. */
  const without = useMemo(() => ({ ...plan, modules: undefined }), [plan]);
  const { result, error, isUpdating } = useCalculationOf(plan);
  const { result: before } = useCalculationOf(without);
  if (error) return <ErrorBanner error={error} />;
  if (!result || !before) return null;
  const numbers = [
    { label: 'Maszyny', format: formatInteger, value: machinesOf },
    { label: 'Prąd', format: formatPower, value: ({ power }: CalculationResult) => power.averageElectricWatts },
  ];
  return (
    <div className={cx(styles.effect, isUpdating && styles.updating)} aria-live="polite">
      <dl className={styles.numbers}>
        {numbers.map(({ label, format, value }) => (
          <div key={label}>
            <dt>{label}</dt>
            <dd>
              {format(value(before))} → <b>{format(value(result))}</b>
            </dd>
          </div>
        ))}
      </dl>
      <div className={styles.needed}>
        {neededModules(result).map(({ moduleId, count }) => (
          <span key={moduleId}>
            <ModuleIcon id={moduleId} size={22} />
            {formatInteger(count)}×
          </span>
        ))}
      </div>
      <p>Po lewej bez doboru modułów, po prawej z nim. Niżej moduły potrzebne do całej fabryki.</p>
    </div>
  );
}
