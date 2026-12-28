import { Copy, Gauge, Group, Minimize2, PackageCheck, Ungroup } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Field, fieldStyles, Segmented } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { showError, useToastStore } from '../../stores/toastStore';
import type { Amount } from '../../types/calculation';
import type { FactoryLayout, LayoutAnalysis, LayoutGroup } from '../../types/layout';
import { buildList, missingIngredients, scopeBalance, type BuildEntry } from '../../utils/estimate';
import { formatInteger, formatPercent, formatPower, formatRate, plural } from '../../utils/format';
import { renameGroup } from '../../utils/groups';
import calculation from '../calculation/calculation.module.css';
import { DrawnBelts } from '../logistics/DrawnBelts';
import { LayoutSummary } from './PlannerInspector';
import styles from './tools.module.css';

type Tab = 'summary' | 'estimate';

const TABS: { value: Tab; label: string }[] = [
  { value: 'summary', label: 'Podsumowanie' },
  { value: 'estimate', label: 'Kosztorys' },
];

/** Differences below this share come from rounding, not from the factory. */
const REACHED = 0.9999;

function Streams({ title, note, amounts, critical }: { title: string; note?: string; amounts: Amount[]; critical?: boolean }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  if (amounts.length === 0) return null;
  return (
    <div className={calculation.part}>
      <h3 className={calculation.partTitle}>{title}</h3>
      {note && <p className={calculation.sub}>{note}</p>}
      {amounts.map(({ itemId, perSecond }) => (
        <div key={itemId} className={calculation.amount}>
          <ItemIcon id={itemId} size={20} />
          <span>{index.itemName(itemId)}</span>
          <span className={critical ? styles.critical : undefined}>{formatRate(perSecond, unitOf(itemId))}</span>
        </div>
      ))}
    </div>
  );
}

function Balance({ layout, analysis, scope, isBusy, onOptimize, onShrink }: ScopeProps & Pick<ScopePanelProps, 'isBusy' | 'onOptimize' | 'onShrink'>) {
  const { products, external, shortages } = scopeBalance(layout, analysis, scope);
  if (products.length + external.length + shortages.length === 0) return null;
  const { targets } = analysis;
  const reachesTargets = targets.length > 0 && targets.every(({ delivered, demanded }) => delivered >= demanded * REACHED);
  return (
    <>
      <Streams
        title={reachesTargets ? 'Brak zapasu' : 'Za mało przy pełnej pracy'}
        note={reachesTargets ? 'Cele są osiągnięte. Gdyby jednak wszystkie maszyny pracowały naraz, zabrakłoby:' : undefined}
        amounts={shortages}
        critical={!reachesTargets}
      />
      {shortages.length > 0 && (
        <div className={styles.optimize}>
          <Button variant="primary" icon={Gauge} disabled={isBusy} onClick={onOptimize}>
            {scope ? 'Optymalizuj całą fabrykę' : 'Optymalizuj'}
          </Button>
          <p className={calculation.sub}>Dokłada maszyny, taśmy, rury i brakujące składniki, aż każda maszyna będzie mogła pracować bez przerwy.</p>
        </div>
      )}
      {shortages.length === 0 && reachesTargets && !scope && (
        <div className={styles.optimize}>
          <Button icon={Minimize2} disabled={isBusy} onClick={onShrink}>
            Zmniejsz do minimum
          </Button>
          <p className={calculation.sub}>Dla oszczędnych: usuwa zapas maszyn. Cele zostają osiągnięte, ale część maszyn będzie czasem czekać na składniki.</p>
        </div>
      )}
      <Streams title="Gotowe produkty przy pełnej pracy" amounts={products} />
      <Streams title="Trzeba dostarczyć" amounts={external} />
    </>
  );
}

function BuildEntries({ title, entries }: { title: string; entries: BuildEntry[] }) {
  const index = useGameIndex();
  if (entries.length === 0) return null;
  return (
    <div className={calculation.part}>
      <h3 className={calculation.partTitle}>{title}</h3>
      {entries.map(({ id, needed, built }) => (
        <div key={id} className={calculation.amount}>
          <ItemIcon id={id} size={24} />
          <span>{index.itemName(id)}</span>
          <span>
            {built > 0 && <span className={calculation.sub}>stoi {formatInteger(built)}, zostało </span>}
            {formatInteger(Math.ceil(needed - built))}
          </span>
        </div>
      ))}
    </div>
  );
}

function Estimate({ layout, analysis, scope }: ScopeProps) {
  const index = useGameIndex();
  const list = buildList(layout, analysis, index, scope);
  const ingredients = missingIngredients(list, index);
  const needed = list.machines.reduce((sum, entry) => sum + entry.needed, 0);
  const built = list.machines.reduce((sum, entry) => sum + entry.built, 0);
  if (needed === 0) return <p className={calculation.sub}>Dodaj maszyny, a pojawi się tu lista rzeczy do zbudowania.</p>;
  const copy = () => {
    const lines = [...list.machines, ...list.modules, ...list.beacons, ...list.accumulators]
      .filter((entry) => entry.needed > entry.built)
      .map((entry) => `${entry.needed - entry.built}× ${index.itemName(entry.id)}`);
    navigator.clipboard
      .writeText(lines.join('\n'))
      .then(() => useToastStore.getState().show({ tone: 'success', message: 'Lista skopiowana.' }))
      .catch(showError);
  };
  return (
    <>
      <div className={calculation.part}>
        <h3 className={calculation.partTitle}>Postęp budowy</h3>
        <Meter share={built / needed} label="Postęp budowy" />
        <p className={calculation.sub}>
          Stoi {formatInteger(built)} z {formatInteger(needed)} {plural(needed, 'maszyny', 'maszyn', 'maszyn')} ({formatPercent(built / needed)}).
          Postawione maszyny oznaczysz ikoną na schemacie.
        </p>
      </div>
      <BuildEntries title="Maszyny do postawienia" entries={list.machines} />
      <BuildEntries title="Moduły" entries={list.modules} />
      <BuildEntries title="Beacony" entries={list.beacons} />
      <BuildEntries title="Akumulatory" entries={list.accumulators} />
      <BuildEntries title="Składniki na to, czego brakuje" entries={ingredients} />
      <Button icon={Copy} disabled={built >= needed} onClick={copy}>
        Kopiuj listę zakupów
      </Button>
    </>
  );
}

interface ScopeProps {
  layout: FactoryLayout;
  analysis: LayoutAnalysis;
  /** Elements to count; `undefined` means the whole drawing. */
  scope?: ReadonlySet<string>;
}

interface ScopePanelProps extends ScopeProps {
  /** What the plan draws: without separate furnaces, which then count as a delivery of plates. */
  shown: FactoryLayout;
  group?: LayoutGroup;
  onChange: (layout: FactoryLayout) => void;
  onGroup: () => void;
  onUngroup: () => void;
  onMarkBuilt: () => void;
  isBusy: boolean;
  onOptimize: () => void;
  onShrink: () => void;
  onChangeBelts: (beltId: string) => void;
  onLocate: (elementId: string) => void;
}

function ScopeHead({ scope, group, layout, analysis, onChange, onGroup, onUngroup, onMarkBuilt }: ScopePanelProps) {
  const states = analysis.nodes.filter(({ id }) => scope?.has(id));
  const count = scope?.size ?? 0;
  return (
    <div className={calculation.part}>
      <h2 className={calculation.headName}>
        {group ? 'Grupa' : `Zaznaczenie: ${formatInteger(count)} ${plural(count, 'element', 'elementy', 'elementów')}`}
      </h2>
      {group && (
        <Field label="Nazwa grupy">
          <input
            className={fieldStyles.input}
            value={group.name}
            maxLength={100}
            aria-label="Nazwa grupy"
            onChange={(event) => event.target.value.trim() !== '' && onChange(renameGroup(layout, group.id, event.target.value))}
          />
        </Field>
      )}
      <dl className={calculation.facts}>
        <dt>Maszyny</dt>
        <dd>{formatInteger(layout.nodes.reduce((sum, node) => sum + (scope?.has(node.id) ? (node.machineCount ?? 0) : 0), 0))}</dd>
        <dt>Średni pobór mocy</dt>
        <dd>{formatPower(states.reduce((sum, state) => sum + state.averageElectricWatts, 0))}</dd>
      </dl>
      <div className={styles.scopeActions}>
        {group ? (
          <Button icon={Ungroup} onClick={onUngroup}>
            Rozwiąż grupę
          </Button>
        ) : (
          <Button icon={Group} onClick={onGroup}>
            Zgrupuj
          </Button>
        )}
        <Button icon={PackageCheck} onClick={onMarkBuilt}>
          Oznacz jako zbudowane
        </Button>
      </div>
    </div>
  );
}

/** Totals and the building list of the whole drawing, a group or whatever is selected. */
export function ScopePanel(props: ScopePanelProps) {
  const { layout, shown, analysis, scope, isBusy, onOptimize, onShrink, onChangeBelts, onLocate } = props;
  const [tab, setTab] = useState<Tab>('summary');
  return (
    <div className={calculation.inspector}>
      <Segmented label="Widok panelu" value={tab} options={TABS} onChange={setTab} />
      {scope && <ScopeHead {...props} />}
      {tab === 'summary' && !scope && <LayoutSummary layout={layout} shown={shown} analysis={analysis} onLocate={onLocate} />}
      {tab === 'summary' && !scope && <DrawnBelts layout={layout} isBusy={isBusy} onChange={onChangeBelts} />}
      {tab === 'summary' ? <Balance {...{ layout: shown, analysis, scope, isBusy, onOptimize, onShrink }} /> : <Estimate {...{ layout: shown, analysis, scope }} />}
    </div>
  );
}
