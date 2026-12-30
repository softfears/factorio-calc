import { Handle, Position, type NodeProps } from '@xyflow/react';
import { ArrowDownToLine, CircleAlert, CirclePause, Lock, LockOpen, PackageCheck, Truck, type LucideIcon } from 'lucide-react';
import { memo } from 'react';
import { ItemIcon, MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useProjectStore } from '../../stores/projectStore';
import type { FlowStatus, LayoutNode } from '../../types/layout';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber, formatPercent, formatPower, formatRate, fromUnit, toUnit, unitLabel } from '../../utils/format';
import { FLOW_STATUS_LABELS } from '../../utils/labels';
import { isLaboratoryWork } from '../../utils/laboratoryWork';
import { changeNode } from '../../utils/layoutEdit';
import { countEdit, isBuilt, setBuilt, setLocked, streamEdit } from '../../utils/nodeEdits';
import { hasFooter, type FactoryFlowNode, type FactoryNodeData } from './flowTypes';
import { InlineNumber } from './InlineNumber';
import { ModuleIcon } from '../equipment/ModuleIcon';
import styles from './planner.module.css';
import tools from './tools.module.css';

function edit(node: LayoutNode, change: Partial<LayoutNode>) {
  const { layout, setLayout } = useProjectStore.getState();
  if (layout) setLayout(changeNode(layout, node.id, change));
}

/** Smaller differences come only from rounding machines up and are not worth a second number. */
const NOTICEABLE = 0.005;

const STATUS_ICONS: Partial<Record<FlowStatus, LucideIcon>> = {
  BOTTLENECK: CircleAlert,
  STARVED: CircleAlert,
  BLOCKED: CircleAlert,
  IDLE: CirclePause,
};

/** An item with its real stream and, when it differs, the stream that the machines are able to handle. */
function Port({ data, itemId, side }: { data: FactoryNodeData; itemId: string; side: 'input' | 'output' }) {
  const index = useGameIndex();
  const unit = useUnitOf()(itemId);
  const { node, state, unsupplied } = data;
  const isInput = side === 'input';
  const rateIn = (amounts = isInput ? state?.inputs : state?.outputs) => amounts?.find((amount) => amount.itemId === itemId)?.perSecond;
  const rate = rateIn() ?? 0;
  const full = rateIn(isInput ? state?.fullInputs : state?.fullOutputs);
  const isLocked = node.lock?.itemId === itemId && node.lock.ratePerSecond !== undefined;
  const name = index.itemName(itemId);
  const isPartial = full !== undefined && Math.abs(full - rate) > full * NOTICEABLE;
  const isEditable = node.type !== 'BUS' && (node.type !== 'MACHINES' || node.machineCount !== undefined);
  const isMissing = isInput && unsupplied.includes(itemId);
  const text = (
    <>
      {formatNumber(toUnit(rate, unit))}
      {isPartial && <span className={isLocked ? tools.lockedValue : undefined}> / {formatNumber(toUnit(full, unit))}</span>}
    </>
  );
  return (
    <div
      className={cx(styles.port, styles[side])}
      title={`${name}: ${formatRate(rate, unit)}${isPartial ? `, przy pełnej pracy ${formatRate(full, unit)}` : ''}${isMissing ? '. Brak źródła' : ''}`}
    >
      <Handle
        id={itemId}
        type={isInput ? 'target' : 'source'}
        position={isInput ? Position.Left : Position.Right}
        className={cx(styles.handle, index.isFluid(itemId) && styles.fluidHandle, index.isEnergy(itemId) && styles.energyHandle)}
        aria-label={`${isInput ? 'Wejście' : 'Wyjście'}: ${name}`}
      />
      <ItemIcon id={itemId} size={20} />
      <span className={cx(styles.detail, isMissing && tools.unsupplied, isLocked && tools.lockedValue)}>
        {isEditable ? (
          <InlineNumber
            label={`${name} ${unitLabel(unit)}`}
            value={toUnit(isLocked ? (node.lock?.ratePerSecond ?? 0) : (full ?? rate), unit)}
            onCommit={(amount) => edit(node, streamEdit(node, state, itemId, fromUnit(amount, unit)))}
          >
            {text}
          </InlineNumber>
        ) : (
          text
        )}
      </span>
    </div>
  );
}

function Footer({ data }: { data: FactoryNodeData }) {
  const { node, state } = data;
  const change = (apply: typeof setLocked, value: boolean) => {
    const { layout, setLayout } = useProjectStore.getState();
    if (layout) setLayout(apply(layout, new Set([node.id]), value));
  };
  const isLocked = node.lock !== undefined;
  const built = isBuilt(node);
  const lockLabel = isLocked ? 'Odblokuj wartość' : 'Zablokuj wartość, aby dopasowanie ilości jej nie zmieniało';
  const builtLabel = built ? 'Zbudowane. Kliknij, aby cofnąć' : 'Oznacz jako zbudowane';
  const LockIcon = isLocked ? Lock : LockOpen;
  return (
    <div className={cx(tools.footer, styles.detail)}>
      <span className={tools.powerAndModules}>
        {node.type === 'MACHINES' && state ? formatPower(state.averageElectricWatts) : ''}
        {state?.setup?.modules?.map(({ moduleId, count }) => (
          <span key={moduleId}>
            <ModuleIcon id={moduleId} size={16} />
            {count}
          </span>
        ))}
      </span>
      {node.type === 'MACHINES' && (
        <button
          type="button"
          className={cx('nodrag', tools.toggle, tools.builtToggle)}
          aria-pressed={built}
          aria-label={builtLabel}
          title={builtLabel}
          onClick={() => change(setBuilt, !built)}
        >
          <PackageCheck size={16} aria-hidden />
        </button>
      )}
      <button
        type="button"
        className={cx('nodrag', tools.toggle)}
        aria-pressed={isLocked}
        aria-label={lockLabel}
        title={lockLabel}
        onClick={() => change(setLocked, !isLocked)}
      >
        <LockIcon size={15} aria-hidden />
      </button>
    </div>
  );
}

/** Many laboratories side by side, as they stand in the game. */
function LabBlock({ machineId }: { machineId: string }) {
  return (
    <span className={tools.labBlock}>
      {[0, 1, 2, 3].map((at) => (
        <MachineIcon key={at} id={machineId} size={18} />
      ))}
    </span>
  );
}

function Title({ data }: { data: FactoryNodeData }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const { node, state } = data;
  if (node.type === 'MACHINES' && node.recipeId) {
    const machineId = state?.machineId ?? node.setup?.machineId;
    const isWork = isLaboratoryWork(node.recipeId);
    return (
      <>
        {isWork && machineId ? <LabBlock machineId={machineId} /> : <RecipeIcon id={node.recipeId} size={36} />}
        <div className={styles.title}>
          <div className={styles.name}>
            {index.recipeName(node.recipeId)}
            {isWork && state && ` ${formatNumber(toUnit(state.fullOutputs[0]?.perSecond ?? 0, 'PER_MINUTE'))} SPM`}
          </div>
          <div className={cx(styles.machine, styles.detail)}>
            {machineId ? (
              <>
                <MachineIcon id={machineId} size={18} />
                <InlineNumber
                  label="Liczba maszyn"
                  integer
                  value={node.machineCount ?? 0}
                  className={node.lock && !node.lock.itemId ? tools.lockedValue : undefined}
                  onCommit={(count) => edit(node, countEdit(count))}
                >
                  {formatInteger(node.machineCount ?? 0)} ×
                </InlineNumber>
                {index.machineName(machineId)}
              </>
            ) : (
              'bez maszyny'
            )}
          </div>
        </div>
      </>
    );
  }
  const itemId = node.itemId ?? '';
  const isSource = node.type === 'SOURCE';
  const limit = node.ratePerSecond;
  const unit = unitOf(itemId);
  const EndIcon = isSource ? Truck : ArrowDownToLine;
  return (
    <>
      <ItemIcon id={itemId} size={36} />
      <div className={styles.title}>
        <div className={styles.name}>{index.itemName(itemId)}</div>
        <div className={cx(styles.machine, styles.detail)}>
          <EndIcon size={14} aria-hidden />
          {isSource
            ? `Dostawa ${limit === undefined ? 'bez limitu' : `do ${formatRate(limit, unit)}`}`
            : limit === undefined
              ? 'Odbiór nadwyżki'
              : `Cel ${formatRate(limit, unit)}`}
        </div>
      </div>
    </>
  );
}

/** Machines, a delivery or an outlet. Every connector stands for one item. */
export const FactoryNode = memo(function FactoryNode({ data, selected }: NodeProps<FactoryFlowNode>) {
  const { node, ports, state } = data;
  const status = state?.status ?? 'OK';
  const StatusIcon = STATUS_ICONS[status];
  const showsLoad = state !== undefined && (node.type !== 'SOURCE' || node.ratePerSecond !== undefined);
  return (
    <div className={cx(styles.node, styles[node.type.toLowerCase()], styles[status.toLowerCase()], selected && styles.selected, isBuilt(node) && tools.built)}>
      <div className={styles.header}>
        <Title data={data} />
        {StatusIcon && (
          <span className={styles.status} title={FLOW_STATUS_LABELS[status]} aria-label={FLOW_STATUS_LABELS[status]}>
            <StatusIcon size={18} aria-hidden />
          </span>
        )}
      </div>
      <div className={styles.load} title={showsLoad ? `Obciążenie: ${formatPercent(state.utilization)}` : undefined}>
        {showsLoad && <span style={{ width: `${Math.min(state.utilization, 1) * 100}%` }} />}
      </div>
      <div className={styles.ports}>
        <div>
          {ports.inputs.map((itemId) => (
            <Port key={itemId} data={data} itemId={itemId} side="input" />
          ))}
        </div>
        <div>
          {ports.outputs.map((itemId) => (
            <Port key={itemId} data={data} itemId={itemId} side="output" />
          ))}
        </div>
      </div>
      {hasFooter(node) && <Footer data={data} />}
    </div>
  );
});
