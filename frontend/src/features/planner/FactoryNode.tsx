import { Handle, Position, type NodeProps } from '@xyflow/react';
import { ArrowDownToLine, CircleAlert, CirclePause, Truck, type LucideIcon } from 'lucide-react';
import { memo } from 'react';
import { ItemIcon, MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { Amount } from '../../types/calculation';
import type { FlowStatus } from '../../types/layout';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber, formatPercent, formatRate, toUnit } from '../../utils/format';
import { FLOW_STATUS_LABELS } from '../../utils/labels';
import type { FactoryFlowNode, FactoryNodeData } from './flowTypes';
import styles from './planner.module.css';

const STATUS_ICONS: Partial<Record<FlowStatus, LucideIcon>> = {
  BOTTLENECK: CircleAlert,
  STARVED: CircleAlert,
  BLOCKED: CircleAlert,
  IDLE: CirclePause,
};

function Port({ itemId, amounts, side }: { itemId: string; amounts?: Amount[]; side: 'input' | 'output' }) {
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const rate = amounts?.find((amount) => amount.itemId === itemId)?.perSecond ?? 0;
  const name = index.itemName(itemId);
  const isInput = side === 'input';
  return (
    <div className={cx(styles.port, styles[side])} title={`${name}: ${formatRate(rate, unit)}`}>
      <Handle
        id={itemId}
        type={isInput ? 'target' : 'source'}
        position={isInput ? Position.Left : Position.Right}
        className={cx(styles.handle, index.isFluid(itemId) && styles.fluidHandle)}
        aria-label={`${isInput ? 'Wejście' : 'Wyjście'}: ${name}`}
      />
      <ItemIcon id={itemId} size={20} />
      <span className={styles.detail}>{formatNumber(toUnit(rate, unit))}</span>
    </div>
  );
}

function Title({ data }: { data: FactoryNodeData }) {
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const { node, state } = data;
  if (node.type === 'MACHINES' && node.recipeId) {
    const machineId = state?.machineId ?? node.setup?.machineId;
    return (
      <>
        <RecipeIcon id={node.recipeId} size={36} />
        <div className={styles.title}>
          <div className={styles.name}>{index.recipeName(node.recipeId)}</div>
          <div className={cx(styles.machine, styles.detail)}>
            {machineId ? (
              <>
                <MachineIcon id={machineId} size={18} />
                {formatInteger(node.machineCount ?? 0)} × {index.machineName(machineId)}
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
    <div className={cx(styles.node, styles[node.type.toLowerCase()], styles[status.toLowerCase()], selected && styles.selected)}>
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
            <Port key={itemId} itemId={itemId} amounts={state?.inputs} side="input" />
          ))}
        </div>
        <div>
          {ports.outputs.map((itemId) => (
            <Port key={itemId} itemId={itemId} amounts={state?.outputs} side="output" />
          ))}
        </div>
      </div>
    </div>
  );
});
