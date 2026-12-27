import type { Amount, Bottleneck } from './calculation';
import type { MachineSetup } from './plan';

/** The drawn factory and its analysis (`/api/v1/factory-layouts`). */

export type LayoutNodeType = 'SOURCE' | 'MACHINES' | 'SINK';

export interface LayoutNode {
  id: string;
  type: LayoutNodeType;
  recipeId?: string;
  itemId?: string;
  machineCount?: number;
  setup?: MachineSetup;
  ratePerSecond?: number;
  x: number;
  y: number;
}

export interface LayoutEdge {
  id: string;
  source: string;
  target: string;
  itemId: string;
  beltId?: string;
  lines: number;
}

export interface FactoryLayout {
  nodes: LayoutNode[];
  edges: LayoutEdge[];
}

export type FlowStatus = 'OK' | 'BOTTLENECK' | 'STARVED' | 'BLOCKED' | 'IDLE';

export interface NodeState {
  id: string;
  status: FlowStatus;
  workingMachines: number;
  utilization: number;
  machineId?: string;
  speed: number;
  productivity: number;
  inputs: Amount[];
  outputs: Amount[];
  averageElectricWatts: number;
  /** Equipment after filling in the defaults of the plan. */
  setup?: MachineSetup;
}

export interface EdgeState {
  id: string;
  perSecond: number;
  capacity: number;
  utilization: number;
  status: FlowStatus;
}

export interface LayoutAnalysis {
  nodes: NodeState[];
  edges: EdgeState[];
  targets: { nodeId: string; itemId: string; demanded: number; delivered: number }[];
  bottlenecks: Bottleneck[];
  violations: { path: string; message: string }[];
  averageElectricWatts: number;
  peakElectricWatts: number;
  machines: number;
}
