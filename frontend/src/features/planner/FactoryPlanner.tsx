import {
  Background,
  BackgroundVariant,
  Controls,
  MiniMap,
  Panel,
  ReactFlow,
  useReactFlow,
  useViewportStore,
  type Connection,
  type FitViewOptions,
  type IsValidConnection,
  type OnConnectEnd,
} from '@xyflow/react';
import '@xyflow/react/dist/base.css';
import { useMutation } from '@tanstack/react-query';
import { WandSparkles } from 'lucide-react';
import { useRef, useState } from 'react';
import { Button } from '../../components/Button';
import { EmptyState } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useLayoutAnalysis } from '../../hooks/useLayoutAnalysis';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError } from '../../stores/toastStore';
import type { FactoryLayout } from '../../types/layout';
import { autoLayout } from '../../utils/autoLayout';
import { cx } from '../../utils/classNames';
import { connect, EMPTY_LAYOUT, removeElements } from '../../utils/layoutEdit';
import { isRealDependency, portsOf } from '../../utils/ports';
import { ErrorBanner } from '../calculation/Messages';
import { AddTargetButton } from '../calculation/TargetsEditor';
import { AddElement, type AddRequest } from './AddElement';
import { FactoryNode } from './FactoryNode';
import { FlowEdge } from './FlowEdge';
import { NODE_WIDTH, nodeSize, type FactoryFlowEdge, type FactoryFlowNode } from './flowTypes';
import { EdgeInspector, LayoutSummary, NodeInspector, PlannerHelp } from './PlannerInspector';
import { PlannerToolbar } from './PlannerToolbar';
import styles from './planner.module.css';
import { useFlowView } from './useFlowView';
import { usePlannerShortcuts } from './usePlannerShortcuts';

const NODE_TYPES = { factory: FactoryNode };
const EDGE_TYPES = { flow: FlowEdge };
/** Below this zoom small labels are unreadable and hidden. */
const FAR_ZOOM = 0.45;
/** Larger diagrams draw only what is on screen. */
const LARGE_LAYOUT = 120;
const FIT_OPTIONS: FitViewOptions<FactoryFlowNode> = { padding: '5%', maxZoom: 1 };
const DELETE_KEYS = ['Delete', 'Backspace'];

const isValidConnection: IsValidConnection<FactoryFlowEdge> = (connection) => isRealDependency(connection);

const minimapColor = (node: FactoryFlowNode) => {
  const status = node.data.state?.status;
  return status === 'BOTTLENECK' || status === 'STARVED' || status === 'BLOCKED' ? '#f2695c' : '#6b7278';
};

function pointerPosition(event: MouseEvent | TouchEvent): { x: number; y: number } | undefined {
  const point = 'changedTouches' in event ? event.changedTouches[0] : event;
  return point && { x: point.clientX, y: point.clientY };
}

export function FactoryPlanner() {
  const index = useGameIndex();
  const { plan, layout: savedLayout, setLayout, undo, redo, undoStack, redoStack } = useProjectStore();
  const layout = savedLayout ?? EMPTY_LAYOUT;
  const { analysis, error } = useLayoutAnalysis();
  const view = useFlowView({ layout, plan, index, analysis, onLayoutChange: setLayout });
  const flow = useReactFlow<FactoryFlowNode, FactoryFlowEdge>();
  const isFar = useViewportStore((state) => state.transform[2] < FAR_ZOOM);
  const canvas = useRef<HTMLDivElement>(null);
  const [adding, setAdding] = useState<AddRequest>();
  const [panelOpen, setPanelOpen] = useState(() => window.innerWidth > 1100);
  usePlannerShortcuts(undo, redo);

  const isEmpty = layout.nodes.length === 0;
  const hasTargets = plan.targets.length > 0;
  const { selected } = view;

  const showAll = () => requestAnimationFrame(() => void flow.fitView(FIT_OPTIONS));
  const arrange = (drawn: FactoryLayout) => {
    const sizes = new Map(
      drawn.nodes.map((node) => [node.id, nodeSize(portsOf(node, drawn.edges, index, plan, view.data.get(node.id)?.state?.machineId))]),
    );
    setLayout(autoLayout(drawn, (id) => sizes.get(id) ?? { width: NODE_WIDTH, height: 100 }));
    showAll();
  };
  const generation = useMutation({ mutationFn: () => layoutApi.generate(plan), onSuccess: arrange, onError: showError });

  const onConnect = ({ source, target, sourceHandle }: Connection) => {
    if (sourceHandle) setLayout(connect(layout, source, target, sourceHandle));
  };
  const onConnectEnd: OnConnectEnd = (event, connection) => {
    const point = pointerPosition(event);
    const itemId = connection.fromHandle?.id;
    if (connection.isValid || connection.toNode || !connection.fromNode || !itemId || !point) return;
    const from = connection.fromHandle.type;
    const { x, y } = flow.screenToFlowPosition(point);
    setAdding({
      kind: 'LINKED',
      x: from === 'source' ? x : x - NODE_WIDTH,
      y: y - 70,
      link: { nodeId: connection.fromNode.id, itemId, from },
    });
  };
  const addInTheMiddle = (kind: AddRequest['kind']) => {
    const box = canvas.current?.getBoundingClientRect();
    if (!box) return;
    const { x, y } = flow.screenToFlowPosition({ x: box.x + box.width / 2, y: box.y + box.height / 2 });
    setAdding({ kind, x: x - NODE_WIDTH / 2, y: y - 50 });
  };
  const remove = (nodes: { id: string }[], edges: { id: string }[]) =>
    setLayout(removeElements(layout, nodes.map(({ id }) => id), edges.map(({ id }) => id)));
  const removeSelected = () =>
    remove(view.nodes.filter((node) => node.selected), view.edges.filter((edge) => edge.selected));
  const locate = (elementId: string) => {
    const edge = layout.edges.find(({ id }) => id === elementId);
    if (!edge) view.select(elementId);
    const ids = edge ? [edge.source, edge.target] : [elementId];
    void flow.fitView({ nodes: ids.map((id) => ({ id })), duration: 300, maxZoom: 1, padding: '20%' });
  };

  const editProps = { layout, onChange: setLayout, onDelete: removeSelected };

  return (
    <div className={styles.planner}>
      <PlannerToolbar
        canGenerate={hasTargets}
        isGenerating={generation.isPending}
        isEmpty={isEmpty}
        canUndo={undoStack.length > 0}
        canRedo={redoStack.length > 0}
        selectedCount={view.selectedCount}
        onGenerate={() => generation.mutate()}
        onArrange={() => arrange(layout)}
        onAdd={addInTheMiddle}
        onUndo={undo}
        onRedo={redo}
        onDelete={removeSelected}
        onShowAll={showAll}
        onTogglePanel={() => setPanelOpen((open) => !open)}
      />
      <div ref={canvas} className={cx(styles.canvas, isFar && styles.far)}>
        <ReactFlow
          nodes={view.nodes}
          edges={view.edges}
          nodeTypes={NODE_TYPES}
          edgeTypes={EDGE_TYPES}
          onNodesChange={view.onNodesChange}
          onEdgesChange={view.onEdgesChange}
          onConnect={onConnect}
          onConnectEnd={onConnectEnd}
          onDelete={({ nodes, edges }) => remove(nodes, edges)}
          isValidConnection={isValidConnection}
          deleteKeyCode={DELETE_KEYS}
          fitView
          fitViewOptions={FIT_OPTIONS}
          minZoom={0.05}
          maxZoom={2}
          snapToGrid
          snapGrid={[20, 20]}
          onlyRenderVisibleElements={layout.nodes.length > LARGE_LAYOUT}
        >
          <Background variant={BackgroundVariant.Dots} gap={20} />
          <Controls showInteractive={false} />
          {!isEmpty && <MiniMap<FactoryFlowNode> pannable zoomable nodeColor={minimapColor} />}
          {!isEmpty && (
            <Panel position="top-left" className={styles.legend}>
              <span>przedmioty</span>
              <span className={styles.legendFluid}>ciecze</span>
              <span className={styles.legendCritical}>za mała przepustowość</span>
            </Panel>
          )}
        </ReactFlow>
        {isEmpty && (
          <div className={styles.overlay}>
            <EmptyState
              title="Narysuj swoją fabrykę"
              action={
                hasTargets ? (
                  <Button variant="primary" icon={WandSparkles} disabled={generation.isPending} onClick={() => generation.mutate()}>
                    Generuj z planu
                  </Button>
                ) : (
                  <AddTargetButton variant="primary" />
                )
              }
            >
              {hasTargets
                ? 'Planer narysuje cały łańcuch policzony w kalkulatorze. Możesz też dodawać maszyny po kolei z paska powyżej.'
                : 'Dodaj produkt, aby wygenerować cały łańcuch, albo dodawaj maszyny po kolei z paska powyżej.'}
            </EmptyState>
          </div>
        )}
        {error && (
          <div className={styles.banner}>
            <ErrorBanner error={error} />
          </div>
        )}
      </div>
      {(selected ?? panelOpen) && (
        <aside className={styles.panel}>
          {selected?.node && <NodeInspector key={selected.node.id} data={selected.node.data} {...editProps} />}
          {selected?.edge?.data && <EdgeInspector key={selected.edge.id} data={selected.edge.data} {...editProps} />}
          {!selected && analysis && <LayoutSummary analysis={analysis} onLocate={locate} />}
          {!selected && <PlannerHelp />}
        </aside>
      )}
      {adding && (
        <AddElement
          request={adding}
          layout={layout}
          onAdded={(extended, nodeId) => {
            setLayout(extended);
            view.select(nodeId);
          }}
          onClose={() => setAdding(undefined)}
        />
      )}
    </div>
  );
}
