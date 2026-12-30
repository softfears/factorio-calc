import {
  Background,
  BackgroundVariant,
  Controls,
  MiniMap,
  ReactFlow,
  useReactFlow,
  useViewportStore,
  type Connection,
  type FitViewOptions,
  type IsValidConnection,
  type OnConnectEnd,
} from '@xyflow/react';
import '@xyflow/react/dist/base.css';
import { ClipboardPaste, Gauge, Plus, SquareDashedMousePointer, WandSparkles, Workflow } from 'lucide-react';
import { useCallback, useMemo, useRef, useState, type DragEvent, type MouseEvent as ReactMouseEvent } from 'react';
import { Button } from '../../components/Button';
import { Segmented } from '../../components/fields';
import { EmptyState } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useLayoutAnalysis } from '../../hooks/useLayoutAnalysis';
import { useSelection } from '../../hooks/useRoute';
import { useProjectStore } from '../../stores/projectStore';
import { useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutNode } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { autoLayout } from '../../utils/autoLayout';
import { isBus, laneHeight, laneLengths } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { fragmentFromText } from '../../utils/fragment';
import { addNode, connect, EMPTY_LAYOUT, insertFragment } from '../../utils/layoutEdit';
import { isRealDependency, portsOf } from '../../utils/ports';
import type { PartStock } from '../../utils/buildingParts';
import { needsFitting } from '../../utils/estimate';
import { removeShown, shownUsers } from '../../utils/smeltingGroup';
import { ErrorBanner } from '../calculation/Messages';
import { BlueprintDialog } from '../blueprints/BlueprintDialog';
import { ExportDialog } from '../blueprints/ExportDialog';
import { useBlueprintPaste } from '../blueprints/useBlueprintPaste';
import { AddElement, type AddRequest } from './AddElement';
import { BusNode } from './BusNode';
import { Catalog, type CatalogChoice } from './Catalog';
import { ContextMenu, type MenuAction } from './ContextMenu';
import { EXPORT, EXTENSION, SCHEME } from './dialogs';
import { FactoryNode } from './FactoryNode';
import { FlowEdge } from './FlowEdge';
import { NODE_WIDTH, nodeSize, type CanvasNode, type FactoryFlowEdge } from './flowTypes';
import { GroupNode } from './GroupNode';
import { PlannerHelp } from './PlannerHelp';
import { EdgeInspector, NodeInspector } from './PlannerInspector';
import { OptimizationDialog } from './OptimizationDialog';
import { PlannerLegend } from './PlannerLegend';
import { PlannerToolbar } from './PlannerToolbar';
import styles from './planner.module.css';
import { SchemeDialog } from './SchemeDialog';
import { ScopePanel } from './ScopePanel';
import { useFlowView } from './useFlowView';
import { useGeneration } from './useGeneration';
import { useLayoutChanges } from './useLayoutChanges';
import { usePlannerClipboard } from './usePlannerClipboard';
import { usePlannerShortcuts } from './usePlannerShortcuts';
import { useSelectionActions } from './useSelectionActions';

const NODE_TYPES = { factory: FactoryNode, bus: BusNode, group: GroupNode };
const EDGE_TYPES = { flow: FlowEdge };
/** Below this zoom small labels are unreadable and hidden. */
const FAR_ZOOM = 0.45;
/** Larger diagrams draw only what is on screen. */
const LARGE_LAYOUT = 120;
const FIT_OPTIONS: FitViewOptions<CanvasNode> = { padding: '5%', maxZoom: 1 };
const DELETE_KEYS = ['Delete', 'Backspace'];

const isValidConnection: IsValidConnection<FactoryFlowEdge> = (connection) => isRealDependency(connection);

const minimapColor = (node: CanvasNode) => {
  if (node.type === 'group') return 'transparent';
  const status = node.data.state?.status;
  return status === 'BOTTLENECK' || status === 'STARVED' || status === 'BLOCKED' ? '#f2695c' : '#6b7278';
};

interface Point {
  x: number;
  y: number;
}

type Addition = 'FACTORY' | 'ELEMENT';

const ADDITIONS: { value: Addition; label: string }[] = [
  { value: 'FACTORY', label: 'Cała fabryka' },
  { value: 'ELEMENT', label: 'Pojedynczy element' },
];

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
  const flow = useReactFlow<CanvasNode, FactoryFlowEdge>();
  const isFar = useViewportStore((state) => state.transform[2] < FAR_ZOOM);
  const canvas = useRef<HTMLDivElement>(null);
  const [adding, setAdding] = useState<AddRequest>();
  const [panelOpen, setPanelOpen] = useState(() => window.innerWidth > 1100);
  /** Dialog in the address; the guide links straight to the choice of a scheme. */
  const [opened, setOpened] = useSelection('planner');
  const [importing, setImporting] = useState<Import>();
  const [isDropping, setIsDropping] = useState(false);
  const [addition, setAddition] = useState<Addition>('FACTORY');
  /** Where the catalogue puts its next element, in the coordinates of the canvas. Open whenever it is set. */
  const [catalogAt, setCatalogAt] = useState<Point>();
  const [wantedParts, setWantedParts] = useState<PartStock>();
  const [menuAt, setMenuAt] = useState<Point & { onCanvas: boolean }>();
  const closeMenu = useCallback(() => setMenuAt(undefined), []);
  const pointer = useRef<Point>(undefined);

  const isEmpty = layout.nodes.length === 0;
  const { selected } = view;
  const isUnfitted = useMemo(() => analysis !== undefined && needsFitting(view.shown, analysis), [view.shown, analysis]);
  const isPartial = view.shown.nodes.length < layout.nodes.length;

  /** New elements are measured first, then the view can move to them. */
  const showSoon = (ids: string[]) =>
    setTimeout(() => void flow.fitView({ nodes: ids.map((id) => ({ id })), duration: 300, maxZoom: 1, padding: '5%' }), 50);
  const showAll = () => requestAnimationFrame(() => void flow.fitView(FIT_OPTIONS));
  const sizeOf = (node: LayoutNode, drawn: FactoryLayout) => {
    if (isBus(node)) return { width: laneLengths(drawn, NODE_WIDTH).get(node.id) ?? 0, height: laneHeight(node.lines) };
    const edges = drawn.edges.filter((edge) => edge.source === node.id || edge.target === node.id);
    const machineId = view.data.get(node.id)?.state?.machineId ?? node.setup?.machineId;
    return nodeSize(node, portsOf(node, edges, index, plan, machineId));
  };
  const tidy = (drawn: FactoryLayout, { logistics }: ProductionPlan) => {
    const sizes = new Map(drawn.nodes.map((node) => [node.id, sizeOf(node, drawn)]));
    return autoLayout(drawn, (id) => sizes.get(id) ?? { width: NODE_WIDTH, height: 100 }, logistics.busSide);
  };
  const arrange = (drawn: FactoryLayout, chosen = plan) => {
    setLayout(tidy(drawn, chosen));
    showAll();
  };
  const generation = useGeneration({
    analysis,
    sizeOf,
    tidy,
    onAdded: (ids) => {
      view.select();
      showSoon(ids);
    },
    onReplaced: showAll,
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
      x: from === 'source' ? x : x - NODE_WIDTH,
      y: y - 70,
      link: { nodeId: connection.fromNode.id, itemId, from },
    });
  };
  const middle = () => {
    const box = canvas.current?.getBoundingClientRect() ?? new DOMRect();
    return flow.screenToFlowPosition({ x: box.x + box.width / 2, y: box.y + box.height / 2 });
  };
  const changes = useLayoutChanges(sizeOf, (ids, suppliedIds) => {
    view.select(...ids);
    showSoon([...ids, ...suppliedIds]);
  });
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
    const inserted = insertFragment(layout, tidy(fragment, plan), importing, { joinBus, sizeOf });
    setLayout(inserted.layout);
    view.select(...inserted.ids);
    showSoon(inserted.ids);
  };
  const remove = (nodes: { id: string }[], edges: { id: string }[]) =>
    setLayout(removeShown(layout, nodes.map(({ id }) => id), edges.map(({ id }) => id)));
  const removeSelected = () =>
    remove(view.nodes.filter((node) => node.selected), view.edges.filter((edge) => edge.selected));

  const { selectedIds, selectedGroup } = view;
  const selectAll = () => view.select(...view.shown.nodes.map(({ id }) => id));
  const completeInputs = (reuse = true) => {
    if (!isEmpty && !changes.isBusy) changes.complete({ layout, nodeIds: [...selectedIds], reuse });
  };
  const selection = useSelectionActions({ layout, view, sizeOf, complete: completeInputs });
  usePlannerClipboard({
    onCopy: selection.selectionText,
    onCut: selection.removeChosen,
    onPaste: (text) => {
      const copied = fragmentFromText(text);
      if (!copied) return false;
      if (copied.datasetId !== plan.datasetId) {
        const message = 'Ten fragment pochodzi z innej wersji danych gry. Zmień ją w Ustawieniach, aby go wkleić.';
        useToastStore.getState().show({ tone: 'error', message });
      } else {
        selection.insertCopy(copied.fragment, pointer.current ? flow.screenToFlowPosition(pointer.current) : middle());
      }
      return true;
    },
  });
  usePlannerShortcuts({ undo, redo, selectAll, complete: completeInputs });

  const addFromCatalog = (choice: CatalogChoice) => {
    if (!catalogAt) return;
    const added = addNode(layout, { ...choice, x: catalogAt.x - NODE_WIDTH / 2, y: catalogAt.y - 50 });
    setLayout(added.layout);
    view.select(added.id);
    setCatalogAt(undefined);
  };
  const addChain = (itemId: string, ratePerSecond: number) => {
    if (!catalogAt) return;
    const target = addNode(layout, { type: 'SINK', itemId, ratePerSecond, x: catalogAt.x - NODE_WIDTH / 2, y: catalogAt.y - 50 });
    changes.complete({ layout: target.layout, nodeIds: [target.id], reuse: false });
    setCatalogAt(undefined);
  };
  const openAddition = (kind: Addition, at: Point) => {
    setAddition(kind);
    setCatalogAt(at);
  };
  const openCatalogAt = (point: Point) => openAddition('ELEMENT', flow.screenToFlowPosition(point));
  const additionTabs = (
    <div className={styles.additionTabs}>
      <Segmented label="Co dodać" value={addition} options={ADDITIONS} onChange={setAddition} />
    </div>
  );

  const canvasActions = (at: Point): MenuAction[] => [
    { icon: Plus, label: 'Dodaj element tutaj', run: () => openCatalogAt(at) },
    ...(isEmpty
      ? []
      : [
          { icon: Gauge, label: 'Dopasuj ilości', run: changes.optimize },
          { icon: Workflow, label: 'Ułóż', run: () => arrange(layout) },
          { icon: SquareDashedMousePointer, label: 'Zaznacz wszystko', shortcut: 'Ctrl+A', run: selectAll },
        ]),
  ];
  const openMenu = (event: MouseEvent | ReactMouseEvent, nodeId?: string) => {
    event.preventDefault();
    const isChosen = nodeId !== undefined && (selectedIds.has(nodeId) || selectedGroup?.id === nodeId);
    if (nodeId !== undefined && !isChosen) view.select(nodeId);
    setMenuAt({ x: event.clientX, y: event.clientY, onCanvas: nodeId === undefined });
  };
  const locate = (elementId: string) => {
    const edge = layout.edges.find(({ id }) => id === elementId);
    // A hidden element is shown by what it feeds.
    const ids = [...new Set((edge ? [edge.source, edge.target] : [elementId]).flatMap((id) => shownUsers(layout, id)))];
    if (!edge) view.select(...ids);
    void flow.fitView({ nodes: ids.map((id) => ({ id })), duration: 300, maxZoom: 1, padding: '20%' });
  };

  const editProps = { layout, onChange: setLayout, onDelete: removeSelected };

  return (
    <div className={styles.planner}>
      <PlannerToolbar
        isBusy={generation.isPending || changes.isBusy}
        isEmpty={isEmpty}
        canUndo={undoStack.length > 0}
        canRedo={redoStack.length > 0}
        selectedCount={view.selectedCount}
        onGenerate={() => setOpened(SCHEME)}
        onImport={() => importInTheMiddle('')}
        onExport={() => setOpened(EXPORT)}
        onArrange={() => arrange(layout)}
        onAdd={() => openAddition('FACTORY', middle())}
        needsFitting={!generation.isPending && isUnfitted}
        onOptimize={changes.optimize}
        onComplete={() => completeInputs()}
        onUndo={undo}
        onRedo={redo}
        onDelete={removeSelected}
        onShowAll={showAll}
        onTogglePanel={() => setPanelOpen((open) => !open)}
      />
      <div
        ref={canvas}
        className={cx(styles.canvas, isFar && styles.far)}
        onPointerMove={({ clientX, clientY }) => {
          pointer.current = { x: clientX, y: clientY };
        }}
        onDoubleClick={({ target, clientX, clientY }) => {
          if (target instanceof Element && target.classList.contains('react-flow__pane')) openCatalogAt({ x: clientX, y: clientY });
        }}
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
          onNodeContextMenu={(event, node) => openMenu(event, node.id)}
          onSelectionContextMenu={(event) => openMenu(event, [...selectedIds][0])}
          onPaneContextMenu={(event) => openMenu(event)}
          zoomOnDoubleClick={false}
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
          {!isEmpty && <MiniMap<CanvasNode> pannable zoomable nodeColor={minimapColor} />}
          {!isEmpty && (
            <PlannerLegend layout={layout} isPartial={isPartial} onExport={() => setOpened(EXPORT)} />
          )}
        </ReactFlow>
        {isEmpty && (
          <div className={styles.overlay}>
            <EmptyState
              title="Narysuj swoją fabrykę"
              action={
                <div className={styles.starts}>
                  <Button variant="primary" icon={WandSparkles} disabled={generation.isPending} onClick={() => setOpened(SCHEME)}>
                    Wybierz schemat fabryki
                  </Button>
                  <Button icon={ClipboardPaste} onClick={() => importInTheMiddle('')}>
                    Wklej blueprint z Factorio
                  </Button>
                </div>
              }
            >
              Wybierz zwartą fabrykę albo main bus, wklej blueprint skopiowany w grze albo
              kliknij dwukrotnie puste miejsce i dodawaj maszyny po kolei.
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
      {(selected ?? (panelOpen || selectedIds.size > 1)) && (
        <aside className={styles.panel}>
          {selected?.node && <NodeInspector key={selected.node.id} data={selected.node.data} {...editProps} />}
          {selected?.edge?.data && <EdgeInspector key={selected.edge.id} data={selected.edge.data} {...editProps} />}
          {!selected && analysis && (
            <ScopePanel
              layout={layout}
              shown={view.shown}
              analysis={analysis}
              scope={selectedIds.size > 0 ? selectedIds : undefined}
              group={selectedGroup}
              onChange={setLayout}
              onGroup={selection.groupSelected}
              onUngroup={selection.ungroup}
              onMarkBuilt={() => selection.markBuilt(true)}
              isBusy={generation.isPending || changes.isBusy}
              onOptimize={changes.optimize}
              onShrink={changes.shrink}
              onChangeBelts={changes.changeBelts}
              onLocate={locate}
            />
          )}
          {!selected && selectedIds.size === 0 && <PlannerHelp />}
        </aside>
      )}
      {opened === SCHEME && (
        <SchemeDialog
          mode="replace"
          isEmpty={isEmpty}
          onChoose={generation.replace}
          onClose={() => setOpened(undefined)}
        />
      )}
      {opened === EXPORT && !isEmpty && (
        <ExportDialog
          layout={layout}
          isBusy={changes.isBusy}
          onChangeBelts={changes.changeBelts}
          onArrangeLaboratories={changes.arrangeLaboratories}
          onMakeParts={(parts) => {
            setOpened(undefined);
            setWantedParts(parts);
            openAddition('FACTORY', { x: 0, y: 0 });
          }}
          onClose={() => setOpened(undefined)}
        />
      )}
      {changes.report && (
        <OptimizationDialog
          report={changes.report}
          onUndo={() => {
            undo();
            changes.closeReport();
          }}
          onClose={changes.closeReport}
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
      {catalogAt && addition === 'ELEMENT' && (
        <Catalog tabs={additionTabs} onAdd={addFromCatalog} onAddChain={addChain} onClose={() => setCatalogAt(undefined)} />
      )}
      {catalogAt && addition === 'FACTORY' && (
        <SchemeDialog
          mode="add"
          isEmpty={isEmpty}
          tabs={additionTabs}
          wantedParts={wantedParts}
          onChoose={generation.add}
          onClose={() => {
            setCatalogAt(undefined);
            setWantedParts(undefined);
          }}
        />
      )}
      {opened === EXTENSION && (
        <SchemeDialog
          mode="add"
          isEmpty={isEmpty}
          onChoose={generation.add}
          onClose={() => setOpened(undefined)}
        />
      )}
      {menuAt && (
        <ContextMenu {...menuAt} actions={menuAt.onCanvas ? canvasActions(menuAt) : selection.menuActions()} onClose={closeMenu} />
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
