import { SpaceTools } from '../features/calculation/SpaceTools';
import { LogisticsFix } from '../features/calculation/LogisticsFix';
import { ItemIcon } from '../components/GameIcon';
import { EmptyState, Section } from '../components/Section';
import table from '../components/table.module.css';
import { ErrorBanner, NoticeList } from '../features/calculation/Messages';
import { StepInspector } from '../features/calculation/StepInspector';
import { StepTable } from '../features/calculation/StepTable';
import { AddTargetButton, TargetsEditor } from '../features/calculation/TargetsEditor';
import { PowerSummary } from '../features/power/PowerSummary';
import { ResumeDraft } from '../features/projects/ResumeDraft';
import { ItemSupply } from '../features/recipes/ItemSupply';
import { useCalculation } from '../hooks/useCalculation';
import { useSelection } from '../hooks/useRoute';
import { cx } from '../utils/classNames';
import { formatInteger, formatPower, formatRate, plural } from '../utils/format';
import { useGameIndex } from '../hooks/useGameData';
import { useUnitOf } from '../hooks/useUnitOf';
import page from './page.module.css';

function ImportedItems() {
  const { result } = useCalculation();
  const unitOf = useUnitOf();
  const index = useGameIndex();
  const imported = result?.items.filter((item) => item.imported > 0) ?? [];
  if (imported.length === 0) return null;
  return (
    <Section title="Dostawy z zewnątrz">
      {imported.map((item) => (
        <div key={item.itemId}>
          {index.recipesProducing(item.itemId).length > 0 ? (
            <ItemSupply itemId={item.itemId} />
          ) : (
            <span className={table.name}>
              <ItemIcon id={item.itemId} /> {index.itemName(item.itemId)}
            </span>
          )}
          <div className={table.sub}>{formatRate(item.imported, unitOf(item.itemId))}</div>
        </div>
      ))}
    </Section>
  );
}

export function CalculatorPage() {
  const { result, error, isUpdating, isPlanned } = useCalculation();
  const [selectedId, setSelectedId] = useSelection('calculator');
  const selected = result?.steps.find((step) => step.recipeId === selectedId);
  const machines = result?.machines.reduce((sum, machine) => sum + machine.built, 0) ?? 0;

  return (
    <div className={cx(page.panes, selected && page.withInspector)}>
      <aside className={page.side}>
        <Section title="Cele produkcji">
          <TargetsEditor />
        </Section>
        <Section title="Zasilanie">
          <PowerSummary result={result} />
        </Section>
        <SpaceTools />
        <ImportedItems />
      </aside>
      <div className={page.main}>
        {!isPlanned && (
          <EmptyState
            title="Wybierz, co chcesz produkować"
            action={
              <>
                <AddTargetButton variant="primary" />
                <ResumeDraft />
              </>
            }
          >
            Dodaj produkt i podaj wydajność. Kalkulator rozwinie cały łańcuch aż do surowców i policzy maszyny,
            energię oraz taśmociągi.
          </EmptyState>
        )}
        {error && <ErrorBanner error={error} />}
        {result && (
          <div className={cx(page.stack, isUpdating && page.updating)}>
            <Section
              title="Etapy produkcji"
              actions={
                <span className={table.sub}>
                  {formatInteger(machines)} {plural(machines, 'maszyna', 'maszyny', 'maszyn')}, średnio{' '}
                  {formatPower(result.power.averageElectricWatts)}
                </span>
              }
            >
              <StepTable result={result} selectedId={selectedId} onSelect={setSelectedId} />
              {!isUpdating && !error && <LogisticsFix issues={result.bottlenecks} />}
            </Section>
            <NoticeList notices={result.notices} />
          </div>
        )}
      </div>
      {selected && (
        <aside className={page.inspector}>
          <StepInspector step={selected} onClose={() => setSelectedId(undefined)} />
        </aside>
      )}
    </div>
  );
}
