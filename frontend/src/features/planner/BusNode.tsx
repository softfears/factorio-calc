import { EdgeLabelRenderer, Handle, Position, useConnection, type NodeProps } from '@xyflow/react';
import { CircleAlert } from 'lucide-react';
import { memo, type CSSProperties } from 'react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useProjectStore } from '../../stores/projectStore';
import { isOnBelt, planBeltId } from '../../utils/belts';
import { beltColor } from '../../utils/blueprintView';
import { drawnBelts, laneHeight } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { formatInteger, formatPercent, formatRate, plural } from '../../utils/format';
import { FLOW_STATUS_LABELS } from '../../utils/labels';
import type { FactoryFlowNode } from './flowTypes';
import styles from './planner.module.css';

/** The name repeats along the lane, so it stays in sight on a long bus. */
const LABEL_EVERY = 900;

/** One item of the main bus: its belts side by side, with a connector at each end and along the whole lane. */
export const BusNode = memo(function BusNode({ data, selected, positionAbsoluteX, positionAbsoluteY }: NodeProps<FactoryFlowNode>) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const connecting = useConnection((connection) => (connection.inProgress ? connection.fromHandle.type : undefined));
  const planBelt = useProjectStore((state) => planBeltId(state.plan, index));
  const { node, state, laneLength = 0 } = data;
  const itemId = node.itemId ?? '';
  const name = index.itemName(itemId);
  const lines = node.lines ?? 1;
  const beltId = node.beltId ?? planBelt;
  const count = `${formatInteger(lines)} ${index.isFluid(itemId) ? plural(lines, 'rura', 'rury', 'rur') : plural(lines, 'taśma', 'taśmy', 'taśm')}`;
  const status = state?.status ?? 'OK';
  const isCritical = status === 'BOTTLENECK' || status === 'STARVED' || status === 'BLOCKED';
  const labels = Array.from({ length: Math.max(1, Math.ceil(laneLength / LABEL_EVERY)) }, (_, at) => at * LABEL_EVERY);
  return (
    <div
      className={cx(styles.lane, index.isFluid(itemId) && styles.fluidLane, index.isEnergy(itemId) && styles.energyLane, isCritical && styles.laneCritical, selected && styles.selected)}
      style={{ width: laneLength, height: laneHeight(lines), '--lane-length': `${laneLength}px`, '--belt': beltColor(beltId) } as CSSProperties}
      title={`Linia main busa, ${name}${index.isEnergy(itemId) ? '' : `, ${count}`}: ${FLOW_STATUS_LABELS[status]}, wykorzystanie ${formatPercent(state?.utilization ?? 0)}`}
    >
      <Handle
        id={itemId}
        type="target"
        position={Position.Left}
        className={cx(styles.handle, connecting === 'source' && styles.laneTarget)}
        aria-label={`Wejście linii main busa: ${name}`}
      />
      <Handle
        id={itemId}
        type="source"
        position={Position.Right}
        className={cx(styles.handle, connecting === 'target' && styles.laneTarget)}
        aria-label={`Wyjście linii main busa: ${name}`}
      />
      {Array.from({ length: drawnBelts(lines) }, (_, belt) => (
        <span key={belt} className={styles.belt} />
      ))}
      <EdgeLabelRenderer>
        {labels.map((at) => (
          <span
            key={at}
            className={cx(styles.laneLabel, isCritical && styles.laneCritical)}
            style={{ transform: `translate(${positionAbsoluteX + at + 16}px, ${positionAbsoluteY + laneHeight(lines) / 2}px) translateY(-50%)` }}
          >
            {isCritical && <CircleAlert size={14} aria-hidden />}
            <ItemIcon id={itemId} size={20} />
            <span className={styles.name}>{name}</span>
            {!index.isEnergy(itemId) && <span className={styles.laneCount}>{count}</span>}
            <span className={styles.detail}>{formatRate(state?.inputs[0]?.perSecond ?? 0, unitOf(itemId))}</span>
            {isOnBelt(itemId, index) && <ItemIcon id={beltId} size={18} />}
          </span>
        ))}
      </EdgeLabelRenderer>
    </div>
  );
});
