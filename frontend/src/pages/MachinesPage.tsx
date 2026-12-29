import { X } from 'lucide-react';
import { useState } from 'react';
import { IconButton } from '../components/Button';
import { Segmented } from '../components/fields';
import { MachineIcon, RecipeIcon } from '../components/GameIcon';
import { Meter } from '../components/Meter';
import { EmptyState } from '../components/Section';
import table from '../components/table.module.css';
import calculation from '../features/calculation/calculation.module.css';
import { AddTargetButton } from '../features/calculation/TargetsEditor';
import { ErrorBanner } from '../features/calculation/Messages';
import { ModuleIcon } from '../features/equipment/ModuleIcon';
import { SetupEditor } from '../features/equipment/SetupEditor';
import { useCalculation } from '../hooks/useCalculation';
import { useGameIndex } from '../hooks/useGameData';
import { useOwnedPlan } from '../hooks/useOwnedPlan';
import { useSelection } from '../hooks/useRoute';
import { useProjectStore } from '../stores/projectStore';
import type { CalculationResult, MachineSummary } from '../types/calculation';
import type { Machine } from '../types/gameData';
import { cx } from '../utils/classNames';
import { formatInteger, formatNumber, formatPercent, formatPower } from '../utils/format';
import { toSlots } from '../utils/equipment';
import { modulesOfMachine } from '../utils/moduleChoice';
import { withEntry } from '../utils/plan';
import page from './page.module.css';

type Scope = 'used' | 'all';

const SCOPES: { value: Scope; label: string }[] = [
  { value: 'used', label: 'W tej fabryce' },
  { value: 'all', label: 'Wszystkie z gry' },
];

const ENERGY_LABELS: Record<Machine['energy']['type'], string> = {
  ELECTRIC: 'prąd',
  BURNER: 'paliwo',
  HEAT: 'ciepło',
  NONE: 'bez zasilania',
};

/** The modules set for all machines of the kind, or those that the program has chosen for its steps. */
function Modules({ machineId, chosen }: { machineId: string; chosen: string[] }) {
  const modules = useOwnedPlan().machineSetups[machineId]?.modules;
  return (
    <span className={table.name} style={{ gap: 2 }}>
      {(modules ? toSlots(modules).map(({ moduleId }) => moduleId) : chosen).map((id, position) => (
        <ModuleIcon key={position} id={id} size={20} />
      ))}
    </span>
  );
}

function MachineRow({ machine, summary, modules, selected, onSelect }: {
  machine: Machine;
  summary?: MachineSummary;
  modules: string[];
  selected: boolean;
  onSelect: () => void;
}) {
  const load = summary && summary.built > 0 ? summary.required / summary.built : undefined;
  return (
    <tr className={cx(table.clickable, selected && table.selected)} onClick={onSelect}>
      <td>
        <button type="button" className={table.name} aria-pressed={selected}>
          <MachineIcon id={machine.id} size={28} />
          {machine.name}
        </button>
      </td>
      <td className={cx(table.number, table.strong)}>{summary && formatInteger(summary.built)}</td>
      <td className={table.number}>{summary && formatNumber(summary.required)}</td>
      <td className={table.optional} style={{ width: 90 }}>{load !== undefined && <Meter share={load} label="Obciążenie" />}</td>
      <td className={table.number}>{load !== undefined && formatPercent(load)}</td>
      <td className={cx(table.number, table.optional)}>{formatNumber(machine.speed)}×</td>
      <td className={table.number}>
        {summary && summary.averageElectricWatts > 0 && formatPower(summary.averageElectricWatts)}
      </td>
      <td className={cx(table.number, table.optional)}>{summary && summary.peakElectricWatts > 0 && formatPower(summary.peakElectricWatts)}</td>
      <td className={table.number}>{summary && summary.fuelWatts > 0 && formatPower(summary.fuelWatts)}</td>
      <td>
        <Modules machineId={machine.id} chosen={modules} />
      </td>
    </tr>
  );
}

function MachineInspector({ machine, result, onClose }: { machine: Machine; result?: CalculationResult; onClose: () => void }) {
  const index = useGameIndex();
  const { machineSetups, modules } = useOwnedPlan();
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const own = machineSetups[machine.id] ?? {};
  const steps = result?.steps.filter((step) => step.machineId === machine.id) ?? [];
  const { energy } = machine;
  return (
    <div className={calculation.inspector}>
      <header className={calculation.head}>
        <MachineIcon id={machine.id} size={40} />
        <div>
          <h2 className={calculation.headName}>{machine.name}</h2>
          <div className={calculation.sub}>
            {machine.size.join('×')} pól, {ENERGY_LABELS[energy.type]}
          </div>
        </div>
        <IconButton icon={X} label="Zamknij szczegóły" onClick={onClose} />
      </header>
      <dl className={calculation.facts}>
        <dt>Szybkość podstawowa</dt>
        <dd>{formatNumber(machine.speed)}×</dd>
        {energy.activeWatts !== undefined && energy.activeWatts > 0 && (
          <>
            <dt>Pobór podczas pracy</dt>
            <dd>{formatPower(energy.activeWatts)}</dd>
          </>
        )}
        {energy.drainWatts !== undefined && energy.drainWatts > 0 && (
          <>
            <dt>Pobór stały</dt>
            <dd>{formatPower(energy.drainWatts)}</dd>
          </>
        )}
        {machine.baseProductivity !== undefined && machine.baseProductivity > 0 && (
          <>
            <dt>Wbudowana produktywność</dt>
            <dd>+{formatPercent(machine.baseProductivity)}</dd>
          </>
        )}
      </dl>
      <div className={page.part}>
        <h3 className={calculation.partTitle}>Domyślne wyposażenie</h3>
        <p className={calculation.sub}>
          Obowiązuje na wszystkich etapach z tą maszyną. Etap z własnym wyposażeniem w kalkulatorze go nie używa.
        </p>
        <SetupEditor
          key={machine.id}
          machine={machine}
          own={own}
          effective={own}
          moduleLevel={modules?.tier}
          onChange={(setup) => updatePlan({ machineSetups: withEntry(machineSetups, machine.id, setup) })}
        />
      </div>
      {steps.length > 0 && (
        <div className={page.part}>
          <h3 className={calculation.partTitle}>Gdzie pracuje</h3>
          {steps.map((step) => (
            <div key={step.recipeId} className={calculation.amount}>
              <RecipeIcon id={step.recipeId} size={20} />
              <span>{index.recipeName(step.recipeId)}</span>
              <span>
                {formatInteger(step.machinesBuilt)} <span className={table.sub}>({formatNumber(step.machinesRequired)})</span>
              </span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

export function MachinesPage() {
  const index = useGameIndex();
  const { result, error, isUpdating, isPlanned } = useCalculation();
  const [scope, setScope] = useState<Scope>('used');
  const [selectedId, setSelectedId] = useSelection('machines');
  const used = new Map(result?.machines.map((summary) => [summary.machineId, summary]));
  const machines = index.dataset.machines
    .filter((machine) => scope === 'all' || used.has(machine.id))
    .sort((a, b) => (used.get(b.id)?.built ?? 0) - (used.get(a.id)?.built ?? 0));
  const selected = selectedId ? index.machines.get(selectedId) : undefined;

  return (
    <div className={cx(page.panes, selected ? page.inspectorOnly : page.single)}>
      <div className={page.main}>
        <div className={page.toolbar}>
          <Segmented label="Zakres" value={scope} options={SCOPES} onChange={setScope} />
          <span className={table.sub}>Wybierz maszynę, aby ustawić moduły i beacony.</span>
        </div>
        {error && <ErrorBanner error={error} />}
        {!isPlanned && scope === 'used' && (
          <EmptyState title="Fabryka nie ma jeszcze maszyn" action={<AddTargetButton variant="primary" />}>
            Dodaj produkt, aby zobaczyć potrzebne maszyny, albo przełącz listę na wszystkie maszyny z gry.
          </EmptyState>
        )}
        {result && machines.length === 0 && <p className={page.lead}>Ten plan nie potrzebuje maszyn, bo wszystko przychodzi z zewnątrz.</p>}
        {machines.length > 0 && (
          <div className={cx(table.scroll, isUpdating && page.updating)}>
            <table className={table.table}>
              <thead>
                <tr>
                  <th>Maszyna</th>
                  <th className={table.number}>Do postawienia</th>
                  <th className={table.number}>Teoretycznie</th>
                  <th className={table.optional} />
                  <th className={table.number}>Obciążenie</th>
                  <th className={cx(table.number, table.optional)}>Szybkość</th>
                  <th className={table.number}>Średnia moc</th>
                  <th className={cx(table.number, table.optional)}>Moc szczytowa</th>
                  <th className={table.number}>Paliwo</th>
                  <th>Moduły</th>
                </tr>
              </thead>
              <tbody>
                {machines.map((machine) => (
                  <MachineRow
                    key={machine.id}
                    machine={machine}
                    summary={used.get(machine.id)}
                    modules={modulesOfMachine(result, machine.id)}
                    selected={machine.id === selectedId}
                    onSelect={() => setSelectedId(machine.id)}
                  />
                ))}
              </tbody>
            </table>
          </div>
        )}
      </div>
      {selected && (
        <aside className={page.inspector}>
          <MachineInspector machine={selected} result={result} onClose={() => setSelectedId(undefined)} />
        </aside>
      )}
    </div>
  );
}
