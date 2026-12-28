import { BaseEdge, EdgeLabelRenderer, getBezierPath, type EdgeProps } from '@xyflow/react';
import { TriangleAlert } from 'lucide-react';
import { memo } from 'react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useProjectStore } from '../../stores/projectStore';
import { isOnBelt, planBeltId } from '../../utils/belts';
import { branchPath } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { formatPercent, formatRate } from '../../utils/format';
import type { FactoryFlowEdge } from './flowTypes';
import styles from './planner.module.css';

/** One item stream, labelled with its real flow and the number of belts or pipelines. */
export const FlowEdge = memo(function FlowEdge(props: EdgeProps<FactoryFlowEdge>) {
  const { id, data, selected, sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition } = props;
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const planBelt = useProjectStore((state) => planBeltId(state.plan, index));
  const [bezier, bezierX, bezierY] = getBezierPath({ sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition });
  if (!data) return null;
  const { edge, state, problem, dimmed, branch } = data;
  const isTaking = branch?.side === 'in';
  const laneY = isTaking ? sourceY : targetY;
  const blockY = isTaking ? targetY : sourceY;
  const routed = branch && branchPath({ ...branch, blockX: isTaking ? targetX : sourceX, blockY, laneY });
  const path = routed?.path ?? bezier;
  const labelX = routed?.x ?? bezierX;
  const labelY = routed ? blockY - Math.sign(blockY - laneY) * 24 : bezierY;
  const isFluid = index.isFluid(edge.itemId);
  const isFull = state?.status === 'BOTTLENECK';
  const tone = problem || isFull ? styles.edgeCritical : isFluid ? styles.edgeFluid : index.isEnergy(edge.itemId) ? styles.edgeEnergy : undefined;
  const title = problem ?? `${index.itemName(edge.itemId)}, wykorzystanie ${formatPercent(state?.utilization ?? 0)}`;

  /** The connector already shows the item and its rate, so a branch is labelled only when there is more to say. */
  const showsLabel = !routed || selected || problem !== undefined || isFull || edge.lines > 1;

  return (
    <>
      <BaseEdge
        id={id}
        path={path}
        interactionWidth={18}
        className={cx(styles.edge, tone, state?.status === 'IDLE' && styles.edgeIdle, selected && styles.edgeSelected, dimmed && styles.dimmed)}
      />
      {routed && <rect x={routed.x - 5} y={laneY - 8} width={10} height={16} rx={2} className={cx(styles.tap, tone, selected && styles.edgeSelected, dimmed && styles.dimmed)} />}
      {showsLabel && (
        <EdgeLabelRenderer>
          <div
            className={cx(styles.edgeLabel, (problem || isFull) && styles.edgeLabelCritical, selected && styles.edgeLabelSelected, dimmed && styles.dimmed)}
            style={{ transform: `translate(-50%, -50%) translate(${labelX}px, ${labelY}px)` }}
            title={title}
          >
            {(problem || isFull) && <TriangleAlert size={12} aria-hidden />}
            <ItemIcon id={edge.itemId} size={16} />
            {formatRate(state?.perSecond ?? 0, unitOf(edge.itemId))}
            {edge.lines > 1 && <span className={styles.lines}>{edge.lines}×</span>}
            {isOnBelt(edge.itemId, index) && <ItemIcon id={edge.beltId ?? planBelt} size={14} />}
          </div>
        </EdgeLabelRenderer>
      )}
    </>
  );
});
