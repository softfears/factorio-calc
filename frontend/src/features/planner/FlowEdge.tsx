import { BaseEdge, EdgeLabelRenderer, getBezierPath, type EdgeProps } from '@xyflow/react';
import { TriangleAlert } from 'lucide-react';
import { memo } from 'react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { cx } from '../../utils/classNames';
import { formatPercent, formatRate } from '../../utils/format';
import type { FactoryFlowEdge } from './flowTypes';
import styles from './planner.module.css';

/** One item stream, labelled with its real flow and the number of belts or pipelines. */
export const FlowEdge = memo(function FlowEdge(props: EdgeProps<FactoryFlowEdge>) {
  const { id, data, selected, sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition } = props;
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const [path, labelX, labelY] = getBezierPath({ sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition });
  if (!data) return null;
  const { edge, state, problem, dimmed } = data;
  const isFluid = index.isFluid(edge.itemId);
  const isFull = state?.status === 'BOTTLENECK';
  const tone = problem || isFull ? styles.edgeCritical : isFluid ? styles.edgeFluid : undefined;
  const title = problem ?? `${index.itemName(edge.itemId)}, wykorzystanie ${formatPercent(state?.utilization ?? 0)}`;

  return (
    <>
      <BaseEdge
        id={id}
        path={path}
        interactionWidth={18}
        className={cx(styles.edge, tone, state?.status === 'IDLE' && styles.edgeIdle, selected && styles.edgeSelected, dimmed && styles.dimmed)}
      />
      <EdgeLabelRenderer>
        <div
          className={cx(styles.edgeLabel, (problem || isFull) && styles.edgeLabelCritical, selected && styles.edgeLabelSelected, dimmed && styles.dimmed)}
          style={{ transform: `translate(-50%, -50%) translate(${labelX}px, ${labelY}px)` }}
          title={title}
        >
          {(problem || isFull) && <TriangleAlert size={12} aria-hidden />}
          <ItemIcon id={edge.itemId} size={16} />
          {formatRate(state?.perSecond ?? 0, unit)}
          {edge.lines > 1 && <span className={styles.lines}>{edge.lines}×</span>}
        </div>
      </EdgeLabelRenderer>
    </>
  );
});
