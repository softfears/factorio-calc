import { Locate, Trash2 } from 'lucide-react';
import { Button } from '../../components/Button';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useProjectStore } from '../../stores/projectStore';
import type { FactoryLayout, LayoutAnalysis, LayoutNode } from '../../types/layout';
import type { MachineSetup } from '../../types/plan';
import { beltTiers, planBeltId } from '../../utils/belts';
import { formatInteger, formatNumber, formatPercent, formatPower, formatRate, fromUnit, toUnit, unitLabel } from '../../utils/format';
import { FLOW_STATUS_LABELS } from '../../utils/labels';
import { changeEdge, changeNode } from '../../utils/layoutEdit';
import { countEdit } from '../../utils/nodeEdits';
import calculation from '../calculation/calculation.module.css';
import { BottleneckList } from '../calculation/Messages';
import { SetupEditor } from '../equipment/SetupEditor';
import { RecipeFormula } from '../recipes/RecipeFormula';
import type { FactoryNodeData, FlowEdgeData } from './flowTypes';
import styles from './planner.module.css';
import tools from './tools.module.css';

interface EditProps {
  layout: FactoryLayout;
  onChange: (layout: FactoryLayout) => void;
  onDelete: () => void;
}

function RateField({ node, label, placeholder, onChange }: {
  node: LayoutNode;
  label: string;
  placeholder: string;
  onChange: (ratePerSecond: number | undefined) => void;
}) {
  const unit = useUnitOf()(node.itemId ?? '');
  const title = `${label} ${unitLabel(unit)}`;
  return (
    <Field label={title}>
      <NumberField
        label={title}
        value={node.ratePerSecond === undefined ? undefined : toUnit(node.ratePerSecond, unit)}
        min={0.0001}
        placeholder={placeholder}
        onChange={(amount) => onChange(fromUnit(amount, unit))}
        onClear={() => onChange(undefined)}
      />
    </Field>
  );
}

function MachineFields({ data, layout, onChange }: { data: FactoryNodeData } & Omit<EditProps, 'onDelete'>) {
  const index = useGameIndex();
  const { node, state } = data;
  const recipe = node.recipeId ? index.recipes.get(node.recipeId) : undefined;
  const machine = state?.machineId ? index.machines.get(state.machineId) : undefined;
  if (!recipe) return null;
  const effective = state?.setup ?? {};
  /** The first change copies what applied so far, so nothing but the changed part differs. */
  const changeSetup = (setup: MachineSetup | undefined) =>
    onChange(changeNode(layout, node.id, { setup: setup && !node.setup ? { ...effective, ...setup } : setup }));
  return (
    <>
      <RecipeFormula recipe={recipe} />
      {machine && (
        <>
          <Field label="Liczba maszyn">
            <NumberField
              label="Liczba maszyn"
              value={node.machineCount ?? 0}
              max={1_000_000}
              integer
              onChange={(machineCount) => onChange(changeNode(layout, node.id, countEdit(machineCount)))}
            />
          </Field>
          <dl className={calculation.facts}>
            <dt>Pracuje średnio</dt>
            <dd>{formatNumber(state?.workingMachines ?? 0)}</dd>
            <dt>Obciążenie</dt>
            <dd>{formatPercent(state?.utilization ?? 0)}</dd>
            <dt>Średni pobór mocy</dt>
            <dd>{formatPower(state?.averageElectricWatts ?? 0)}</dd>
            {state && state.accumulators > 0 && (
              <>
                <dt>Potrzebne akumulatory</dt>
                <dd>{formatInteger(state.accumulators)}</dd>
              </>
            )}
          </dl>
          <SetupEditor
            key={`${node.id}/${machine.id}`}
            machine={machine}
            recipe={recipe}
            own={node.setup ?? {}}
            effective={effective}
            onChange={changeSetup}
          />
        </>
      )}
    </>
  );
}

/** Belt tier and the number of parallel lines; the same for a connection and a lane of the main bus. */
function LineFields({ itemId, beltId, lines, onChange }: {
  itemId: string;
  beltId?: string;
  lines: number;
  onChange: (change: { beltId?: string; lines?: number }) => void;
}) {
  const index = useGameIndex();
  const planBelt = useProjectStore((state) => planBeltId(state.plan, index));
  const isFluid = index.isFluid(itemId);
  if (!index.isTransported(itemId)) return null;
  const linesLabel = isFluid ? 'Równoległe rurociągi' : 'Równoległe taśmociągi';
  return (
    <>
      {!isFluid && (
        <Field label="Taśmociąg">
          <Select
            label="Taśmociąg"
            value={beltId ?? planBelt}
            options={beltTiers(index.dataset.belts).map(({ id, name }) => ({ value: id, label: name }))}
            onChange={(chosen) => onChange({ beltId: chosen })}
          />
        </Field>
      )}
      <Field label={linesLabel}>
        <NumberField label={linesLabel} value={lines} min={1} max={10_000} integer onChange={(count) => onChange({ lines: count })} />
      </Field>
    </>
  );
}

function BusFields({ data, layout, onChange }: { data: FactoryNodeData } & Omit<EditProps, 'onDelete'>) {
  const unit = useUnitOf()(data.node.itemId ?? '');
  const { node, state } = data;
  const flow = state?.inputs[0]?.perSecond ?? 0;
  return (
    <>
      <p className={calculation.sub}>Linia main busa: jeden przedmiot na równoległych taśmach wzdłuż całej fabryki. Wszystkie bloki, które z niej biorą, dzielą się jej przepustowością.</p>
      <dl className={calculation.facts}>
        <dt>Przepływ</dt>
        <dd>{formatRate(flow, unit)}</dd>
        <dt>Wykorzystanie</dt>
        <dd>{formatPercent(state?.utilization ?? 0)}</dd>
        <dt>Zasila etapów</dt>
        <dd>{formatInteger(layout.edges.filter((edge) => edge.source === node.id).length)}</dd>
      </dl>
      <LineFields
        itemId={node.itemId ?? ''}
        beltId={node.beltId}
        lines={node.lines ?? 1}
        onChange={(change) => onChange(changeNode(layout, node.id, change))}
      />
    </>
  );
}

export function NodeInspector({ data, layout, onChange, onDelete }: { data: FactoryNodeData } & EditProps) {
  const index = useGameIndex();
  const { node, state } = data;
  const changeRate = (ratePerSecond: number | undefined) => onChange(changeNode(layout, node.id, { ratePerSecond }));
  return (
    <div className={calculation.inspector}>
      <header className={calculation.head}>
        {node.recipeId ? <RecipeIcon id={node.recipeId} size={40} /> : <ItemIcon id={node.itemId ?? ''} size={40} />}
        <div>
          <h2 className={calculation.headName}>
            {node.recipeId ? index.recipeName(node.recipeId) : index.itemName(node.itemId ?? '')}
          </h2>
          <div className={calculation.sub}>{state ? FLOW_STATUS_LABELS[state.status] : 'Sprawdzam…'}</div>
        </div>
      </header>
      {node.type === 'MACHINES' && <MachineFields data={data} layout={layout} onChange={onChange} />}
      {node.type === 'BUS' && <BusFields data={data} layout={layout} onChange={onChange} />}
      {node.type === 'SOURCE' && (
        <RateField node={node} label="Największa dostawa" placeholder="bez limitu" onChange={changeRate} />
      )}
      {node.type === 'SINK' && (
        <RateField node={node} label="Oczekiwana ilość" placeholder="odbiera nadwyżkę" onChange={changeRate} />
      )}
      <Button variant="danger" icon={Trash2} onClick={onDelete}>
        Usuń z układu
      </Button>
    </div>
  );
}

const END_NAMES = { SOURCE: 'dostawa', SINK: 'odbiór', BUS: 'main bus', MACHINES: 'maszyny' };

export function EdgeInspector({ data, layout, onChange, onDelete }: { data: FlowEdgeData } & EditProps) {
  const index = useGameIndex();
  const unit = useUnitOf()(data.edge.itemId);
  const { edge, state, problem } = data;
  const nameOf = (nodeId: string) => {
    const node = layout.nodes.find((candidate) => candidate.id === nodeId);
    if (!node) return '';
    return node.recipeId ? index.recipeName(node.recipeId) : `${index.itemName(node.itemId ?? '')} (${END_NAMES[node.type]})`;
  };
  return (
    <div className={calculation.inspector}>
      <header className={calculation.head}>
        <ItemIcon id={edge.itemId} size={40} />
        <div>
          <h2 className={calculation.headName}>{index.itemName(edge.itemId)}</h2>
          <div className={calculation.sub}>
            {nameOf(edge.source)} → {nameOf(edge.target)}
          </div>
        </div>
      </header>
      {problem && <p>{problem}</p>}
      <dl className={calculation.facts}>
        <dt>Przepływ</dt>
        <dd>{formatRate(state?.perSecond ?? 0, unit)}</dd>
        {index.isTransported(edge.itemId) && (
          <>
            <dt>Przepustowość</dt>
            <dd>{formatRate(state?.capacity ?? 0, unit)}</dd>
            <dt>Wykorzystanie</dt>
            <dd>{formatPercent(state?.utilization ?? 0)}</dd>
          </>
        )}
      </dl>
      <LineFields
        itemId={edge.itemId}
        beltId={edge.beltId}
        lines={edge.lines}
        onChange={(change) => onChange(changeEdge(layout, edge.id, change))}
      />
      <Button variant="danger" icon={Trash2} onClick={onDelete}>
        Usuń połączenie
      </Button>
    </div>
  );
}

const GESTURES = [
  ['Połącz', 'przeciągnij od złącza do złącza z tym samym przedmiotem'],
  ['Dodaj', 'przycisk Dodaj stawia kolejną fabrykę z wybranymi pakietami, dwuklik otwiera katalog'],
  ['Dołóż kolejny etap', 'upuść połączenie na pustym miejscu'],
  ['Zmień liczbę', 'kliknij ją na maszynach. Wpisana wartość zostaje zablokowana'],
  ['Dopasuj ilości', 'pojawia się, gdy po ręcznych zmianach albo wklejeniu czegoś brakuje. Nowa fabryka ma dobrane ilości od razu'],
  ['Uzupełnij składniki', 'klawisz A dobudowuje produkcję aż do surowców'],
  ['Kopiuj i wklej', 'Ctrl+C, Ctrl+X i Ctrl+V, także między projektami'],
  ['Dodaj blueprint', 'skopiuj go w Factorio (Eksportuj do tekstu) i wklej tu Ctrl+V albo upuść na schemat'],
  ['Przenieś do gry', 'pokazuje prawdziwy układ na siatce gry i daje blueprint z maszynami, taśmami, rurami i słupami'],
  ['Edytuj', 'kliknij maszyny lub linię przepływu, prawy przycisk otwiera menu'],
  ['Zaznacz kilka', 'Shift i przeciągnięcie albo Ctrl i kliknięcie'],
  ['Usuń', 'klawisz Delete'],
] as const;

/** How to work with the canvas. */
export function PlannerHelp() {
  return (
    <details className={styles.help} open>
      <summary>Obsługa schematu</summary>
      <dl>
        {GESTURES.map(([action, gesture]) => (
          <div key={action}>
            <dt>{action}</dt>
            <dd>{gesture}</dd>
          </div>
        ))}
      </dl>
    </details>
  );
}

const countMachines = ({ nodes }: FactoryLayout) => nodes.reduce((sum, { machineCount = 0 }) => sum + machineCount, 0);

/** What the drawn factory achieves as a whole. */
export function LayoutSummary({ layout, shown, analysis, onLocate }: {
  layout: FactoryLayout;
  shown: FactoryLayout;
  analysis: LayoutAnalysis;
  onLocate: (elementId: string) => void;
}) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const hiddenMachines = countMachines(layout) - countMachines(shown);
  return (
    <div className={calculation.inspector}>
      <div className={calculation.part}>
        <h2 className={calculation.headName}>Narysowana fabryka</h2>
        <dl className={calculation.facts}>
          <dt>Maszyny</dt>
          <dd>{formatInteger(analysis.machines - hiddenMachines)}</dd>
          <dt>Średni pobór mocy</dt>
          <dd>{formatPower(analysis.averageElectricWatts)}</dd>
          <dt>Szczytowy pobór mocy</dt>
          <dd>{formatPower(analysis.peakElectricWatts)}</dd>
          <dt className={calculation.nested}>maszyny</dt>
          <dd>{formatPower(analysis.peakElectricWatts - analysis.inserterWatts)}</dd>
          <dt className={calculation.nested}>podajniki</dt>
          <dd>{formatPower(analysis.inserterWatts)}</dd>
          {analysis.generatedWatts > 0 && (
            <>
              <dt>Moc elektrowni</dt>
              <dd className={analysis.generatedWatts < analysis.peakElectricWatts ? tools.critical : undefined}>{formatPower(analysis.generatedWatts)}</dd>
            </>
          )}
          {analysis.accumulators > 0 && (
            <>
              <dt>Akumulatory na przerwy</dt>
              <dd>{formatInteger(analysis.accumulators)}</dd>
            </>
          )}
        </dl>
        {hiddenMachines > 0 && <p className={calculation.sub}>Moc obejmuje też osobne piece i ich koparki.</p>}
      </div>
      {analysis.targets.length > 0 && (
        <div className={calculation.part}>
          <h3 className={calculation.partTitle}>Osiągana produkcja</h3>
          {analysis.targets.map((target) => (
            <div key={target.nodeId} className={calculation.amount}>
              <ItemIcon id={target.itemId} size={20} />
              <span>{index.itemName(target.itemId)}</span>
              <span>
                {formatRate(target.delivered, unitOf(target.itemId))}
                <span className={calculation.sub}> z {formatRate(target.demanded, unitOf(target.itemId))}</span>
              </span>
            </div>
          ))}
        </div>
      )}
      <div className={calculation.part}>
        <h3 className={calculation.partTitle}>Wąskie gardła</h3>
        <BottleneckList
          bottlenecks={analysis.bottlenecks}
          limit={20}
          action={{ icon: Locate, label: 'Pokaż na schemacie', run: (entry) => onLocate(entry.elementId) }}
        />
      </div>
    </div>
  );
}
