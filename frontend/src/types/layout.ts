import type { Amount, Bottleneck } from './calculation';
import type { MachineSetup } from './plan';

/** The drawn factory and its analysis (`/api/v1/factory-layouts`). */

/** `BUS` is one item of a main bus, shared by everybody connected to it. */
export type LayoutNodeType = 'SOURCE' | 'MACHINES' | 'SINK' | 'BUS';
/** `CHAIN` connects machines directly, `MAIN_BUS` runs shared items along a bus. */
export type LayoutArrangement = 'CHAIN' | 'MAIN_BUS';

export interface LayoutNode {
  id: string;
  type: LayoutNodeType;
  recipeId?: string;
  itemId?: string;
  machineCount?: number;
  setup?: MachineSetup;
  ratePerSecond?: number;
  /** Belt tier of a `BUS`; the plan's belt when missing. */
  beltId?: string;
  /** Parallel belts or pipelines of a `BUS`. */
  lines?: number;
  /** Kept when the factory is balanced: the number of machines, or one stream of theirs. */
  lock?: { itemId?: string; ratePerSecond?: number };
  /** Machines that already stand in the game. */
  builtCount?: number;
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

/** A named frame around elements. */
export interface LayoutGroup {
  id: string;
  name: string;
  nodeIds: string[];
}

export interface FactoryLayout {
  nodes: LayoutNode[];
  edges: LayoutEdge[];
  groups?: LayoutGroup[];
}

/** A layout after balancing or completing; added elements still need a place on the canvas. */
export interface LayoutChange {
  layout: FactoryLayout;
  addedNodeIds: string[];
  conflicts: { path: string; message: string }[];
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
  /** Streams with all placed machines working without a break; the limit or demand of an end. */
  fullInputs: Amount[];
  fullOutputs: Amount[];
  averageElectricWatts: number;
  /** Needed by solar panels and lightning collectors, otherwise zero. */
  accumulators: number;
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
  /** Part of the peak taken by inserters. */
  inserterWatts: number;
  /** What the drawn generators can deliver, on average over a day. */
  generatedWatts: number;
  accumulators: number;
  machines: number;
}
