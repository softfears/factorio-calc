import type { OnEdgesChange, OnNodesChange, XYPosition } from '@xyflow/react';
import { useMemo, useState } from 'react';
import type { GameIndex } from '../../utils/gameIndex';
import type { FactoryLayout, LayoutAnalysis, LayoutEdge } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { branchTracks, isBus, laneHeight, laneLengths } from '../../utils/bus';
import { groupBox } from '../../utils/groups';
import { moveNodes } from '../../utils/layoutEdit';
import { portsOf } from '../../utils/ports';
import { shownLayout } from '../../utils/smeltingGroup';
import {
  GROUP_HANDLE,
  NODE_WIDTH,
  nodeSize,
  type CanvasNode,
  type FactoryFlowEdge,
  type FactoryFlowNode,
  type FactoryNodeData,
  type GroupFlowNode,
} from './flowTypes';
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
const BELOW_EVERYTHING = -2;

const byId = <T extends { id: string }>(list: T[] | undefined) => new Map(list?.map((entry) => [entry.id, entry]));

/** Translates the project's layout to React Flow elements and its events back to the project. */
export function useFlowView({ layout, plan, index, analysis, onLayoutChange }: FlowViewInput) {
  const [views, setViews] = useState<ReadonlyMap<string, NodeView>>(new Map());
  const [selectedEdges, setSelectedEdges] = useState<ReadonlySet<string>>(new Set());

  const shown = useMemo(() => shownLayout(layout), [layout]);

  const data = useMemo(() => {
    const states = byId(analysis?.nodes);
    const lengths = laneLengths(layout, NODE_WIDTH);
    const edgesOf = new Map<string, LayoutEdge[]>(layout.nodes.map(({ id }) => [id, []]));
    for (const edge of layout.edges) for (const end of new Set([edge.source, edge.target])) edgesOf.get(end)?.push(edge);
    return new Map<string, FactoryNodeData>(
      layout.nodes.map((node) => {
        const state = states.get(node.id);
        const edges = edgesOf.get(node.id) ?? [];
        const ports = portsOf(node, edges, index, plan, state?.machineId ?? node.setup?.machineId);
        const supplied = new Set(edges.filter((edge) => edge.target === node.id).map((edge) => edge.itemId));
        const unsupplied = ports.inputs.filter((itemId) => !supplied.has(itemId));
        return [node.id, { node, state, ports, unsupplied, laneLength: lengths.get(node.id) }];
      }),
    );
  }, [layout, analysis, index, plan]);

  const toElements = (current: ReadonlyMap<string, NodeView>): FactoryFlowNode[] =>
    shown.nodes.map((node) => {
      const { position = { x: node.x, y: node.y }, ...view } = current.get(node.id) ?? {};
      const nodeData = data.get(node.id) ?? { node, ports: portsOf(node, [], index, plan), unsupplied: [] };
      return { ...view, id: node.id, type: isBus(node) ? 'bus' : 'factory', zIndex: isBus(node) ? BELOW_LINES : 0, position, data: nodeData };
    });

  const toGroups = (elements: FactoryFlowNode[], current: ReadonlyMap<string, NodeView>): GroupFlowNode[] => {
    const drawn = byId(elements);
    const boxOf = (id: string) => {
      const element = drawn.get(id);
      if (!element) return undefined;
      const { node, ports, laneLength: length } = element.data;
      const size = isBus(node) ? { width: length ?? 0, height: laneHeight(node.lines) } : nodeSize(node, ports);
      return { ...element.position, ...size };
    };
    return (shown.groups ?? []).flatMap((group) => {
      const box = groupBox(group, boxOf);
      if (!box) return [];
      const { x, y, width, height } = box;
      const { measured, selected } = current.get(group.id) ?? {};
      return {
        id: group.id,
        type: 'group' as const,
        position: { x, y },
        measured,
        selected,
        zIndex: BELOW_EVERYTHING,
        dragHandle: `.${GROUP_HANDLE}`,
        connectable: false,
        // Only the header reacts, so the canvas under the frame works as usual.
        style: { pointerEvents: 'none' as const },
        data: { group, width, height },
      };
    });
  };
  const toFlowNodes = (current: ReadonlyMap<string, NodeView>): CanvasNode[] => {
    const elements = toElements(current);
    return [...toGroups(elements, current), ...elements];
  };

  const selectedNodes = shown.nodes.filter(({ id }) => views.get(id)?.selected).map(({ id }) => id);
  /** With one element selected, everything not connected to it steps back. */
  const focusId = selectedNodes.length === 1 ? selectedNodes[0] : undefined;
  const related = new Set(
    shown.edges
      .filter((edge) => edge.source === focusId || edge.target === focusId)
      .flatMap((edge) => [edge.source, edge.target]),
  );
  const nodes = toFlowNodes(views).map((node) =>
    focusId && node.type !== 'group' && node.id !== focusId && !related.has(node.id) ? { ...node, className: styles.dimmed } : node,
  );

  const edges = useMemo<FactoryFlowEdge[]>(() => {
    const states = byId(analysis?.edges);
    const problems = new Map(analysis?.violations.map(({ path, message }) => [path, message]));
    const tracks = branchTracks(shown);
    const nodesById = byId(shown.nodes);
    const branchOf = (edge: LayoutEdge) => {
      const track = tracks.get(edge.id);
      if (track === undefined) return undefined;
      const side = isBus(nodesById.get(edge.source)) ? ('in' as const) : ('out' as const);
      const lane = nodesById.get(side === 'in' ? edge.source : edge.target);
      return { side, laneX: lane?.x ?? 0, track };
    };
    return shown.edges.map((edge) => ({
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
  }, [shown, analysis, selectedEdges, focusId]);

  const onNodesChange: OnNodesChange<CanvasNode> = (changes) => {
    const groupMoves = new Map<string, { position: XYPosition; dragging: boolean }>();
    const dropped = new Map<string, XYPosition>();
    const saved = new Map(shown.nodes.map(({ id, x, y }) => [id, { x, y }]));
    const frames = byId(toGroups(toElements(new Map()), new Map()));
    for (const change of changes) {
      if (change.type !== 'position' || !change.position) continue;
      const { position, dragging = false } = change;
      const frame = frames.get(change.id);
      if (!frame) {
        if (!dragging) dropped.set(change.id, position);
        continue;
      }
      // A frame has no place of its own: moving it moves its elements by the same distance.
      for (const id of frame.data.group.nodeIds) {
        const start = saved.get(id);
        if (!start) continue;
        const moved = { x: start.x + position.x - frame.position.x, y: start.y + position.y - frame.position.y };
        groupMoves.set(id, { position: moved, dragging });
        if (!dragging) dropped.set(id, moved);
      }
    }
    setViews(
      (current) =>
        new Map(
          changes.applyTo(toFlowNodes(current)).map(({ id, measured, selected, ...node }) => {
            const { dragging, position } = groupMoves.get(id) ?? node;
            return [id, { measured, selected, dragging, position: dragging ? position : undefined }];
          }),
        ),
    );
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
  const [firstNode] = chosenNodes;
  const isSingle = chosenNodes.length + chosenEdges.length === 1;
  const selectedGroup = isSingle && firstNode?.type === 'group' ? firstNode.data.group : undefined;
  /** Details are shown for exactly one element. */
  const selected =
    isSingle && !selectedGroup
      ? { node: firstNode?.type === 'group' ? undefined : firstNode, edge: chosenEdges[0] }
      : undefined;
  /** Elements chosen directly or through their group. */
  const selectedIds = new Set(chosenNodes.flatMap((node) => (node.type === 'group' ? node.data.group.nodeIds : [node.id])));

  return { shown, nodes, edges, data, onNodesChange, onEdgesChange, select, selected, selectedGroup, selectedIds, selectedCount: chosenNodes.length + chosenEdges.length };
}
