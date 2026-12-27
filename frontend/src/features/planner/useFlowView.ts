import type { OnEdgesChange, OnNodesChange, XYPosition } from '@xyflow/react';
import { useMemo, useState } from 'react';
import type { GameIndex } from '../../utils/gameIndex';
import type { FactoryLayout, LayoutAnalysis, LayoutEdge } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { branchTracks, busEnd, isBus, laneLength } from '../../utils/bus';
import { moveNodes } from '../../utils/layoutEdit';
import { portsOf } from '../../utils/ports';
import { NODE_WIDTH, type FactoryFlowEdge, type FactoryFlowNode } from './flowTypes';
import styles from './planner.module.css';

/** What React Flow knows about a node beyond the project: its size, selection and position while dragged. */
type NodeView = Pick<FactoryFlowNode, 'measured' | 'selected' | 'dragging'> & { position?: XYPosition };

interface FlowViewInput {
  layout: FactoryLayout;
  plan: ProductionPlan;
  index: GameIndex;
  analysis?: LayoutAnalysis;
  onLayoutChange: (layout: FactoryLayout) => void;
}

/** Branches cross the lanes of the bus, so they are drawn above them. */
const BELOW_LINES = -1;

const byId = <T extends { id: string }>(list: T[] | undefined) => new Map(list?.map((entry) => [entry.id, entry]));

/** Translates the project's layout to React Flow elements and its events back to the project. */
export function useFlowView({ layout, plan, index, analysis, onLayoutChange }: FlowViewInput) {
  const [views, setViews] = useState<ReadonlyMap<string, NodeView>>(new Map());
  const [selectedEdges, setSelectedEdges] = useState<ReadonlySet<string>>(new Set());

  const data = useMemo(() => {
    const states = byId(analysis?.nodes);
    const end = busEnd(layout, NODE_WIDTH);
    return new Map(
      layout.nodes.map((node) => {
        const state = states.get(node.id);
        const edges = layout.edges.filter((edge) => edge.source === node.id || edge.target === node.id);
        const ports = portsOf(node, edges, index, plan, state?.machineId ?? node.setup?.machineId);
        return [node.id, { node, state, ports, laneLength: isBus(node) ? laneLength(node, end) : undefined }];
      }),
    );
  }, [layout, analysis, index, plan]);

  const toFlowNodes = (current: ReadonlyMap<string, NodeView>): FactoryFlowNode[] =>
    layout.nodes.map((node) => {
      const { position = { x: node.x, y: node.y }, ...view } = current.get(node.id) ?? {};
      const nodeData = data.get(node.id) ?? { node, ports: portsOf(node, [], index, plan) };
      return { ...view, id: node.id, type: isBus(node) ? 'bus' : 'factory', zIndex: isBus(node) ? BELOW_LINES : 0, position, data: nodeData };
    });

  const selectedNodes = layout.nodes.filter(({ id }) => views.get(id)?.selected).map(({ id }) => id);
  /** With one element selected, everything not connected to it steps back. */
  const focusId = selectedNodes.length === 1 ? selectedNodes[0] : undefined;
  const related = new Set(
    layout.edges
      .filter((edge) => edge.source === focusId || edge.target === focusId)
      .flatMap((edge) => [edge.source, edge.target]),
  );
  const nodes = toFlowNodes(views).map((node) =>
    focusId && node.id !== focusId && !related.has(node.id) ? { ...node, className: styles.dimmed } : node,
  );

  const edges = useMemo<FactoryFlowEdge[]>(() => {
    const states = byId(analysis?.edges);
    const problems = new Map(analysis?.violations.map(({ path, message }) => [path, message]));
    const tracks = branchTracks(layout);
    const nodesById = byId(layout.nodes);
    const branchOf = (edge: LayoutEdge) => {
      const track = tracks.get(edge.id);
      if (track === undefined) return undefined;
      const side = isBus(nodesById.get(edge.source)) ? ('in' as const) : ('out' as const);
      const lane = nodesById.get(side === 'in' ? edge.source : edge.target);
      return { side, laneX: lane?.x ?? 0, track };
    };
    return layout.edges.map((edge) => ({
      id: edge.id,
      type: 'flow',
      source: edge.source,
      target: edge.target,
      sourceHandle: edge.itemId,
      targetHandle: edge.itemId,
      selected: selectedEdges.has(edge.id),
      data: {
        edge,
        state: states.get(edge.id),
        problem: problems.get(edge.id),
        branch: branchOf(edge),
        dimmed: focusId !== undefined && edge.source !== focusId && edge.target !== focusId,
      },
    }));
  }, [layout, analysis, selectedEdges, focusId]);

  const onNodesChange: OnNodesChange<FactoryFlowNode> = (changes) => {
    setViews(
      (current) =>
        new Map(
          changes.applyTo(toFlowNodes(current)).map(({ id, measured, selected, dragging, position }) => [
            id,
            { measured, selected, dragging, position: dragging ? position : undefined },
          ]),
        ),
    );
    const dropped = new Map<string, XYPosition>();
    for (const change of changes) {
      if (change.type === 'position' && !change.dragging && change.position) dropped.set(change.id, change.position);
    }
    const moved = dropped.size > 0 ? moveNodes(layout, dropped) : undefined;
    if (moved) onLayoutChange(moved);
  };

  const onEdgesChange: OnEdgesChange<FactoryFlowEdge> = (changes) =>
    setSelectedEdges((current) => {
      const next = new Set(current);
      for (const change of changes) {
        if (change.type === 'select') {
          if (change.selected) next.add(change.id);
          else next.delete(change.id);
        }
      }
      return next;
    });

  const select = (...nodeIds: string[]) => {
    setSelectedEdges(new Set());
    setViews((current) => {
      const next = new Map([...current].map(([id, view]) => [id, { ...view, selected: false }]));
      nodeIds.forEach((id) => next.set(id, { ...current.get(id), selected: true }));
      return next;
    });
  };

  const chosenNodes = nodes.filter((node) => node.selected);
  const chosenEdges = edges.filter((edge) => edge.selected);
  /** Details are shown for exactly one element. */
  const selected =
    chosenNodes.length + chosenEdges.length === 1 ? { node: chosenNodes[0], edge: chosenEdges[0] } : undefined;

  return { nodes, edges, data, onNodesChange, onEdgesChange, select, selected, selectedCount: chosenNodes.length + chosenEdges.length };
}
