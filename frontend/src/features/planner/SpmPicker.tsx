import { Field, NumberField } from '../../components/fields';
import { useCalculationOf } from '../../hooks/useCalculation';
import type { ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { formatInteger, formatPower, plural } from '../../utils/format';
import styles from './planner.module.css';

/** From a first base to what players call a megabase. */
const SIZES = [
  { spm: 10, name: 'Na początek' },
  { spm: 60, name: 'Mała' },
  { spm: 100, name: 'Średnia' },
  { spm: 300, name: 'Duża' },
  { spm: 1000, name: 'Megabaza' },
];

interface SpmPickerProps {
  spm: number | undefined;
  onChange: (spm: number | undefined) => void;
  /** The factory chosen so far, whose size is shown. */
  plan: ProductionPlan;
  /** The number is what the base and the new factory make together. */
  isTotal?: boolean;
}

/** How many of every science pack the factory makes per minute. */
export function SpmPicker({ spm, onChange, plan, isTotal = false }: SpmPickerProps) {
  const { result, isUpdating } = useCalculationOf(plan);
  const machines = result?.machines.reduce((sum, { built }) => sum + built, 0) ?? 0;
  return (
    <div className={styles.spm}>
      <span>{isTotal ? 'Ile nauki na minutę (SPM) chcesz mieć razem z bazą' : 'Ile nauki na minutę (SPM)'}</span>
      <div className={styles.sizes} role="group" aria-label="Science per minute">
        {SIZES.map((size) => (
          <button key={size.spm} type="button" className={styles.size} aria-pressed={size.spm === spm} onClick={() => onChange(size.spm)}>
            <b>{formatInteger(size.spm)}</b>
            <span>{size.name}</span>
          </button>
        ))}
        <Field label="Własna liczba">
          <NumberField label="Science per minute, własna liczba" value={spm} min={1} max={100_000} placeholder="Wpisz SPM" onChange={onChange} onClear={() => onChange(undefined)} />
        </Field>
      </div>
      <p className={cx(styles.spmNote, isUpdating && styles.updating)} aria-live="polite">
        {result && spm !== undefined
          ? `${isTotal ? 'Nowa fabryka' : `Przy ${formatInteger(spm)} SPM ta fabryka`} potrzebuje co najmniej ${formatInteger(machines)} ${plural(machines, 'maszyny', 'maszyn', 'maszyn')} i ${formatPower(result.power.averageElectricWatts)}. Przy rysowaniu program dołoży zapas, żeby szybciej ruszyła.`
          : 'SPM (science per minute) to liczba sztuk każdego wybranego pakietu na minutę. Im więcej, tym szybsze badania i większa fabryka.'}
      </p>
    </div>
  );
}
