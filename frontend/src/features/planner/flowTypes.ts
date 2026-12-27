import type { Edge, Node } from '@xyflow/react';
import type { EdgeState, LayoutEdge, LayoutNode, NodeState } from '../../types/layout';
import type { Ports } from '../../utils/ports';

export interface FactoryNodeData extends Record<string, unknown> {
  node: LayoutNode;
  ports: Ports;
  state?: NodeState;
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
export type FactoryFlowEdge = Edge<FlowEdgeData, 'flow'>;

export const NODE_WIDTH = 250;
const HEADER_HEIGHT = 58;
const ROW_HEIGHT = 28;
const PADDING = 8;

/** Matches the sizes in planner.module.css, so the auto-layout knows them before anything is drawn. */
export function nodeSize(ports: Ports): { width: number; height: number } {
  const rows = Math.max(ports.inputs.length, ports.outputs.length);
  return { width: NODE_WIDTH, height: HEADER_HEIGHT + rows * ROW_HEIGHT + PADDING };
}
