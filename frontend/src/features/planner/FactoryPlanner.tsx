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
import { ClipboardPaste, WandSparkles } from 'lucide-react';
import { useRef, useState, type DragEvent } from 'react';
import { Button } from '../../components/Button';
import { EmptyState } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useLayoutAnalysis } from '../../hooks/useLayoutAnalysis';
import { useSelection } from '../../hooks/useRoute';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutArrangement, LayoutNode } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { autoLayout } from '../../utils/autoLayout';
import { busEnd, isBus, laneHeight, laneLength } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { connect, EMPTY_LAYOUT, insertFragment, removeElements } from '../../utils/layoutEdit';
import { isRealDependency, portsOf } from '../../utils/ports';
import { ErrorBanner } from '../calculation/Messages';
import { BlueprintDialog } from '../blueprints/BlueprintDialog';
import { useBlueprintPaste } from '../blueprints/useBlueprintPaste';
import { AddElement, type AddRequest } from './AddElement';
import { BusNode } from './BusNode';
import { FactoryNode } from './FactoryNode';
import { FlowEdge } from './FlowEdge';
import { NODE_WIDTH, nodeSize, type FactoryFlowEdge, type FactoryFlowNode } from './flowTypes';
import { EdgeInspector, LayoutSummary, NodeInspector, PlannerHelp } from './PlannerInspector';
import { PlannerToolbar } from './PlannerToolbar';
import styles from './planner.module.css';
import { SchemeDialog } from './SchemeDialog';
import { useFlowView } from './useFlowView';
import { usePlannerShortcuts } from './usePlannerShortcuts';

const NODE_TYPES = { factory: FactoryNode, bus: BusNode };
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

interface Import {
  text: string;
  /** Where to put the blueprint, in the coordinates of the canvas. */
  x: number;
  y: number;
}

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
  /** The guide links straight to the choice of a scheme. */
  const [opened, setOpened] = useSelection('planner');
  const [importing, setImporting] = useState<Import>();
  const [isDropping, setIsDropping] = useState(false);
  usePlannerShortcuts(undo, redo);

  const isEmpty = layout.nodes.length === 0;
  const { selected } = view;

  const showAll = () => requestAnimationFrame(() => void flow.fitView(FIT_OPTIONS));
  const sizeOf = (node: LayoutNode, drawn: FactoryLayout) => {
    if (isBus(node)) return { width: laneLength(node, busEnd(drawn, NODE_WIDTH)), height: laneHeight(node.lines) };
    const edges = drawn.edges.filter((edge) => edge.source === node.id || edge.target === node.id);
    const machineId = view.data.get(node.id)?.state?.machineId ?? node.setup?.machineId;
    return nodeSize(portsOf(node, edges, index, plan, machineId));
  };
  const tidy = (drawn: FactoryLayout) => {
    const sizes = new Map(drawn.nodes.map((node) => [node.id, sizeOf(node, drawn)]));
    return autoLayout(drawn, (id) => sizes.get(id) ?? { width: NODE_WIDTH, height: 100 });
  };
  const arrange = (drawn: FactoryLayout) => {
    setLayout(tidy(drawn));
    showAll();
  };
  const generation = useMutation({
    mutationFn: ({ plan: chosen, arrangement }: { plan: ProductionPlan; arrangement: LayoutArrangement }) =>
      layoutApi.generate(chosen, arrangement),
    onSuccess: (drawn, { arrangement }) => {
      arrange(drawn);
      if (arrangement === 'MAIN_BUS' && !drawn.nodes.some(isBus)) {
        const message = 'Ten łańcuch jest za krótki na main bus: żaden przedmiot nie ma czego zasilać po drodze.';
        useToastStore.getState().show({ tone: 'info', message });
      }
    },
    onError: showError,
  });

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
  const middle = () => {
    const box = canvas.current?.getBoundingClientRect() ?? new DOMRect();
    return flow.screenToFlowPosition({ x: box.x + box.width / 2, y: box.y + box.height / 2 });
  };
  const addInTheMiddle = (kind: AddRequest['kind']) => {
    const { x, y } = middle();
    setAdding({ kind, x: x - NODE_WIDTH / 2, y: y - 50 });
  };
  const importInTheMiddle = (text: string) => setImporting({ text, ...middle() });
  useBlueprintPaste(importInTheMiddle);
  const onDrop = async (event: DragEvent) => {
    event.preventDefault();
    setIsDropping(false);
    const at = flow.screenToFlowPosition({ x: event.clientX, y: event.clientY });
    const file = event.dataTransfer.files[0];
    const text = file ? await file.text() : event.dataTransfer.getData('text');
    setImporting({ text, ...at });
  };
  const insertBlueprint = (fragment: FactoryLayout, joinBus: boolean) => {
    if (!importing) return;
    const inserted = insertFragment(layout, tidy(fragment), importing, { joinBus, sizeOf });
    setLayout(inserted.layout);
    view.select(...inserted.ids);
    setTimeout(() => void flow.fitView({ nodes: inserted.ids.map((id) => ({ id })), duration: 300, maxZoom: 1, padding: '15%' }), 50);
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
        isGenerating={generation.isPending}
        isEmpty={isEmpty}
        canUndo={undoStack.length > 0}
        canRedo={redoStack.length > 0}
        selectedCount={view.selectedCount}
        onGenerate={() => setOpened('schemat')}
        onImport={() => importInTheMiddle('')}
        onArrange={() => arrange(layout)}
        onAdd={addInTheMiddle}
        onUndo={undo}
        onRedo={redo}
        onDelete={removeSelected}
        onShowAll={showAll}
        onTogglePanel={() => setPanelOpen((open) => !open)}
      />
      <div
        ref={canvas}
        className={cx(styles.canvas, isFar && styles.far)}
        onDragOver={(event) => {
          event.preventDefault();
          setIsDropping(true);
        }}
        onDragLeave={(event) => {
          if (!event.currentTarget.contains(event.relatedTarget as Node | null)) setIsDropping(false);
        }}
        onDrop={(event) => void onDrop(event)}
      >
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
          elevateNodesOnSelect={false}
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
                <div className={styles.starts}>
                  <Button variant="primary" icon={WandSparkles} disabled={generation.isPending} onClick={() => setOpened('schemat')}>
                    Wybierz schemat fabryki
                  </Button>
                  <Button icon={ClipboardPaste} onClick={() => importInTheMiddle('')}>
                    Wklej blueprint z Factorio
                  </Button>
                </div>
              }
            >
              Zacznij od main busa albo łańcucha policzonego w kalkulatorze, wklej blueprint skopiowany w grze lub dodawaj maszyny po
              kolei z paska powyżej.
            </EmptyState>
          </div>
        )}
        {isDropping && <div className={styles.dropzone}>Upuść blueprint tutaj</div>}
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
      {opened === 'schemat' && (
        <SchemeDialog
          replacesDrawing={!isEmpty}
          onChoose={(chosen, arrangement) => generation.mutate({ plan: chosen, arrangement })}
          onClose={() => setOpened(undefined)}
        />
      )}
      {importing && (
        <BlueprintDialog
          initialText={importing.text}
          layout={layout}
          onPlace={insertBlueprint}
          onClose={() => setImporting(undefined)}
        />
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
