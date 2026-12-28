import { Segmented } from '../components/fields';
import { EmptyState, Section } from '../components/Section';
import { ErrorBanner } from '../features/calculation/Messages';
import { AddTargetButton, TargetsEditor } from '../features/calculation/TargetsEditor';
import { DrawingStatus } from '../features/dashboard/DrawingStatus';
import { FactoryFlow } from '../features/dashboard/FactoryFlow';
import { IssueList } from '../features/dashboard/IssueList';
import styles from '../features/dashboard/dashboard.module.css';
import { ResumeDraft } from '../features/projects/ResumeDraft';
import { useCalculation } from '../hooks/useCalculation';
import { useGameIndex } from '../hooks/useGameData';
import { useUnitOf } from '../hooks/useUnitOf';
import { useProjectStore } from '../stores/projectStore';
import type { CalculationResult } from '../types/calculation';
import type { RateUnit } from '../types/plan';
import { cx } from '../utils/classNames';
import { formatInteger, formatNumber, formatPower, formatRate, plural, toUnit } from '../utils/format';
import { isLaboratoryWork } from '../utils/laboratoryWork';
import page from './page.module.css';

const UNITS: { value: RateUnit; label: string }[] = [
  { value: 'PER_MINUTE', label: 'Na minutę' },
  { value: 'PER_SECOND', label: 'Na sekundę' },
];

/** The whole plan in one sentence. */
function Headline({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const products = result.items.filter((item) => item.demanded > 0 && !index.isEnergy(item.itemId));
  const machines = result.machines.reduce((sum, machine) => sum + machine.built, 0);
  const watts = result.power.peakElectricWatts;
  const { powerPlant: plant } = result;
  const only = products.length === 1 ? products[0] : undefined;
  const isWork = only !== undefined && isLaboratoryWork(only.itemId);
  return (
    <h1 className={styles.headline}>
      {isWork ? 'Aby zużywać w laboratoriach ' : only && index.isResearch(only.itemId) ? 'Aby badać ' : products.length > 0 ? 'Aby wytwarzać ' : 'Aby zasilać inne fabryki mocą '}
      <strong>
        {products.length === 0
          ? formatPower(plant?.demandWatts ?? 0)
          : only && isWork
          ? `${formatNumber(toUnit(only.demanded, 'PER_MINUTE'))} SPM`
          : only
          ? index.isResearch(only.itemId)
            ? `${index.items.get(only.itemId)?.name} w tempie ${formatRate(only.demanded, unitOf(only.itemId))}`
            : `${formatRate(only.demanded, unitOf(only.itemId))} ${index.itemName(only.itemId)}`
          : `${products.length} ${plural(products.length, 'produkt', 'produkty', 'produktów')}`}
      </strong>
      , postaw{' '}
      <strong>
        {formatInteger(machines)} {plural(machines, 'maszynę', 'maszyny', 'maszyn')}
      </strong>
      {plant && products.length > 0 && (
        <>
          {' '}
          razem z elektrownią o mocy <strong>{formatPower(plant.capacityWatts)}</strong>
        </>
      )}
      {!plant && watts > 0 && (
        <>
          {' '}
          i zapewnij <strong>{formatPower(watts)}</strong> prądu
        </>
      )}
      .
    </h1>
  );
}

export function DashboardPage() {
  const { result, error, isUpdating, isPlanned } = useCalculation();
  const description = useProjectStore((state) => state.description);
  const rateUnit = useProjectStore((state) => state.settings.rateUnit);
  const setRateUnit = useProjectStore((state) => state.setRateUnit);

  if (!isPlanned) {
    return (
      <div className={page.page}>
        <EmptyState
          title="Co ma wytwarzać Twoja fabryka?"
          action={
            <>
              <AddTargetButton variant="primary" />
              <ResumeDraft />
            </>
          }
        >
          Wybierz produkt i tempo. Zobaczysz tu, jakie surowce dostarczyć, ile maszyn postawić i co może sprawić kłopot.
        </EmptyState>
      </div>
    );
  }
  return (
    <div className={page.page}>
      {error && (
        <>
          <ErrorBanner error={error} />
          <Section title="Cele produkcji">
            <TargetsEditor />
          </Section>
        </>
      )}
      {!error && result && (
        <>
          <header className={styles.top}>
            <div>
              <Headline result={result} />
              {description && <p className={styles.description}>{description}</p>}
            </div>
            <Segmented label="Jednostka wydajności" value={rateUnit} options={UNITS} onChange={setRateUnit} />
          </header>
          <div className={cx(isUpdating && page.updating)}>
            <FactoryFlow
              result={result}
              issues={
                <Section title="Na co uważać">
                  <IssueList result={result} />
                </Section>
              }
              drawing={
                <Section title="Schemat fabryki">
                  <DrawingStatus result={result} />
                </Section>
              }
            />
          </div>
        </>
      )}
    </div>
  );
}
