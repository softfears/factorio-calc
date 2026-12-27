import type { NodeProps } from '@xyflow/react';
import { Group } from 'lucide-react';
import { memo } from 'react';
import { cx } from '../../utils/classNames';
import { GROUP_HANDLE, type GroupFlowNode } from './flowTypes';
import styles from './tools.module.css';

/** A named frame. Its header drags all elements inside. */
export const GroupNode = memo(function GroupNode({ data, selected }: NodeProps<GroupFlowNode>) {
  return (
    <div className={cx(styles.group, selected && styles.groupSelected)} style={{ width: data.width, height: data.height }}>
      <div className={cx(GROUP_HANDLE, styles.groupHeader)}>
        <Group size={16} aria-hidden />
        <span>{data.group.name}</span>
      </div>
    </div>
  );
});
