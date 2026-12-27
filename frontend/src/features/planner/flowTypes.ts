import type { Edge, Node } from '@xyflow/react';
import type { EdgeState, LayoutEdge, LayoutGroup, LayoutNode, NodeState } from '../../types/layout';
import { isLockable } from '../../utils/nodeEdits';
import type { Ports } from '../../utils/ports';

export interface FactoryNodeData extends Record<string, unknown> {
  node: LayoutNode;
  ports: Ports;
  state?: NodeState;
  /** Inputs that nothing is connected to. */
  unsupplied: string[];
  /** Length of a lane of the main bus. */
  laneLength?: number;
}

export interface FlowEdgeData extends Record<string, unknown> {
  edge: LayoutEdge;
  state?: EdgeState;
  problem?: string;
  /** Not connected to the selected element. */
  dimmed?: boolean;
  /** Set when exactly one end is a lane of the main bus. */
  branch?: { side: 'in' | 'out'; laneX: number; track: number };
}

export type FactoryFlowNode = Node<FactoryNodeData, 'factory' | 'bus'>;
/** A frame around a group. It only follows its elements and is never saved with a place of its own. */
export type GroupFlowNode = Node<{ group: LayoutGroup; width: number; height: number }, 'group'>;
export type CanvasNode = FactoryFlowNode | GroupFlowNode;
export type FactoryFlowEdge = Edge<FlowEdgeData, 'flow'>;

/** Class of the part of a group that drags it. */
export const GROUP_HANDLE = 'group-handle';

export const NODE_WIDTH = 280;
const HEADER_HEIGHT = 58;
const ROW_HEIGHT = 28;
const PADDING = 8;
const FOOTER_HEIGHT = 32;

/** Only elements that can be locked or built have a footer. */
export const hasFooter = isLockable;

/** Matches the sizes in planner.module.css, so the auto-layout knows them before anything is drawn. */
export function nodeSize(node: LayoutNode, ports: Ports): { width: number; height: number } {
  const rows = Math.max(ports.inputs.length, ports.outputs.length);
  return { width: NODE_WIDTH, height: HEADER_HEIGHT + rows * ROW_HEIGHT + PADDING + (hasFooter(node) ? FOOTER_HEIGHT : 0) };
}
