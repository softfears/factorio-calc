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
import {
  ClipboardPaste,
  Copy,
  CopyPlus,
  Gauge,
  Group,
  Lock,
  LockOpen,
  PackageCheck,
  Plus,
  Scissors,
  SquareDashedMousePointer,
  Trash2,
  Ungroup,
  WandSparkles,
  Workflow,
  Wrench,
} from 'lucide-react';
import { useCallback, useRef, useState, type DragEvent, type MouseEvent as ReactMouseEvent } from 'react';
import { Button } from '../../components/Button';
import { Segmented } from '../../components/fields';
import { EmptyState } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useLayoutAnalysis } from '../../hooks/useLayoutAnalysis';
import { useSelection } from '../../hooks/useRoute';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutArrangement, LayoutChange, LayoutNode } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { autoLayout } from '../../utils/autoLayout';
import { keepBelts } from '../../utils/belts';
import { isBus, laneHeight, laneLengths } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import { fragmentFromText, fragmentOf, fragmentToText } from '../../utils/fragment';
import { addGroup, PARTS_LINE, PARTS_STOCK } from '../../utils/groups';
import { keepEquipment } from '../../utils/keepEquipment';
import { addNode, connect, EMPTY_LAYOUT, insertFragment, removeElements } from '../../utils/layoutEdit';
import { isLockable, setBuilt, setLocked } from '../../utils/nodeEdits';
import { isRealDependency, portsOf } from '../../utils/ports';
import type { PartStock } from '../../utils/buildingParts';
import { needsFitting } from '../../utils/estimate';
import { targetsCovering } from '../../utils/sciencePacks';
import { removeShown, separateSmelting, shownUsers } from '../../utils/smeltingGroup';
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
import { EdgeInspector, NodeInspector, PlannerHelp } from './PlannerInspector';
import { OptimizationDialog } from './OptimizationDialog';
import { PlannerToolbar } from './PlannerToolbar';
import styles from './planner.module.css';
import { SchemeDialog, type SchemeChoice } from './SchemeDialog';
import { ScopePanel } from './ScopePanel';
import { useFlowView } from './useFlowView';
import { sayConflicts, useLayoutChanges } from './useLayoutChanges';
import { usePlannerClipboard } from './usePlannerClipboard';
import { usePlannerShortcuts } from './usePlannerShortcuts';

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

/** What the dialog decides besides goals and power. */
const equipmentOf = ({ smelting, flooringId, laboratoryPlace, laboratoryScheme, defence, robots, machineChoices, machineSetups, recipeSetups, modules, researchLevels, logistics, partsLineSide }: ProductionPlan) => ({
  smelting,
  flooringId,
  laboratoryPlace,
  laboratoryScheme,
  defence,
  robots,
  machineChoices,
  machineSetups,
  recipeSetups,
  modules,
  researchLevels,
  logistics,
  partsLineSide,
});

interface Generated {
  drawn: FactoryLayout;
  /** Sections of the line. */
  line: { drawn: FactoryLayout; plan: ProductionPlan }[];
  conflicts: LayoutChange['conflicts'];
}

/** The plan rounds every stage up on its own, so the amounts are fitted to each other before the factory is shown. */
async function draw(plan: ProductionPlan, arrangement: LayoutArrangement, group?: string) {
  const raw = await layoutApi.generate(plan, arrangement);
  // A line of parts works by rules of its own, and its group tells them apart.
  const grouped = group ? addGroup(raw, raw.nodes.map(({ id }) => id), 'Części', group).layout : raw;
  const { layout, conflicts } = await layoutApi.optimize(plan, grouped);
  return { drawn: { ...layout, groups: raw.groups }, conflicts };
}

/** Draws the factory and its line of parts. A power plant that covers the factory gets the line's demand as well. */
async function generate({ plan: wanted, arrangement, isPartsBlock, line = [] }: SchemeChoice): Promise<Generated> {
  const plan: ProductionPlan = isPartsBlock ? { ...wanted, smelting: 'INCLUDED' } : wanted;
  const { power } = plan;
  const sections = await Promise.all(line.map(async (section) => ({ ...(await draw(section, 'CHAIN', PARTS_LINE)), plan: section })));
  const demands = power?.coverFactory ? await Promise.all(sections.map((section) => layoutApi.analyze(section.plan, section.drawn))) : [];
  const extra = demands.reduce((sum, { peakElectricWatts }) => sum + peakElectricWatts, 0) / 1e6;
  const supplied = power ? { ...plan, power: { ...power, extraMegawatts: power.extraMegawatts + extra } } : plan;
  const { drawn, conflicts } = await draw(supplied, arrangement, isPartsBlock ? PARTS_STOCK : undefined);
  return { drawn, line: sections, conflicts: [...conflicts, ...sections.flatMap((section) => section.conflicts)] };
}

/** Between factories that were added one after another. */
const FACTORY_GAP = 160;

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
  const { plan, layout: savedLayout, setLayout, updatePlan, undo, redo, undoStack, redoStack } = useProjectStore();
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
  /** Puts a drawing below another one. */
  const below = (before: FactoryLayout, fragment: FactoryLayout) => {
    const at = { x: Math.min(...before.nodes.map(({ x }) => x)), y: Math.max(...before.nodes.map((node) => node.y + sizeOf(node, before).height)) + FACTORY_GAP };
    return insertFragment(before, fragment, at, { joinBus: false, sizeOf });
  };
  const withLine = (drawn: FactoryLayout, { line }: Generated) => {
    let layout = drawn;
    const ids: string[] = [];
    for (const section of line) {
      const inserted = below(layout, tidy(section.drawn, section.plan));
      layout = inserted.layout;
      ids.push(...inserted.ids);
    }
    return ids.length === 0 ? { layout, ids } : { layout: addGroup(layout, ids, 'Linia części', PARTS_LINE).layout, ids };
  };
  /** Puts a generated factory below everything drawn so far, as a group of its own. */
  const addFactory = (generated: Generated, choice: SchemeChoice) => {
    const { layout: drawnBefore = EMPTY_LAYOUT, plan: current } = useProjectStore.getState();
    const before = keepBelts(keepEquipment(drawnBefore, analysis, current, choice.plan, index), current, choice.plan, index);
    const fragment = tidy(generated.drawn, choice.plan);
    const inserted =
      before.nodes.length === 0
        ? { layout: fragment, ids: fragment.nodes.map(({ id }) => id) }
        : below(before, fragment);
    const smelting = separateSmelting(inserted.layout);
    const grouped = addGroup(inserted.layout, inserted.ids.filter((id) => !smelting.has(id)), choice.name, choice.isPartsBlock ? PARTS_STOCK : undefined);
    const { layout: extended, ids: lineIds } = withLine(grouped.layout, generated);
    const covered = targetsCovering(current.targets, extended, choice.plan.targets);
    // Without a plant of its own the new factory is powered by the one that is already there.
    updatePlan({ ...equipmentOf(choice.plan), targets: targetsCovering(covered, extended, choice.line?.flatMap((section) => section.targets) ?? []), power: choice.plan.power ?? current.power });
    setLayout(extended);
    view.select();
    showSoon([...inserted.ids, ...lineIds]);
  };
  const generation = useMutation({
    mutationFn: (choice: SchemeChoice & { isAdded: boolean }) => generate(choice),
    onSuccess: (generated, { isAdded: isWanted, ...choice }) => {
      const { drawn } = generated;
      const { arrangement } = choice;
      if (useProjectStore.getState().plan.planetId !== choice.plan.planetId) {
        const message = 'Schemat nie został narysowany, bo w trakcie obliczeń zmieniła się planeta. Narysuj go jeszcze raz.';
        useToastStore.getState().show({ tone: 'info', message });
        return;
      }
      const isAdded = isWanted && !choice.replacesBase;
      if (isWanted && !isAdded) updatePlan({ ...equipmentOf(choice.plan), targets: choice.plan.targets, power: choice.plan.power });
      if (isAdded) addFactory(generated, choice);
      else {
        const tidied = tidy(drawn, choice.plan);
        const main = choice.isPartsBlock ? addGroup(tidied, tidied.nodes.map(({ id }) => id), choice.name, PARTS_STOCK).layout : tidied;
        const { layout: complete } = withLine(main, generated);
        if (choice.line) updatePlan({ targets: targetsCovering(choice.plan.targets, complete, choice.line.flatMap((section) => section.targets)) });
        setLayout(complete);
        showAll();
      }
      if (arrangement === 'MAIN_BUS' && !drawn.nodes.some(isBus)) {
        const message = 'Ta fabryka jest za mała na main bus: żaden przedmiot nie ma czego zasilać po drodze. Schemat łączy etapy wprost.';
        useToastStore.getState().show({ tone: 'info', message });
      }
      sayConflicts(generated);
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
  const insertCopy = (fragment: FactoryLayout, at: Point) => {
    const inserted = insertFragment(layout, fragment, at, { joinBus: false, sizeOf });
    setLayout(inserted.layout);
    view.select(...inserted.ids);
  };
  const selectionText = () => (selectedIds.size > 0 ? fragmentToText(fragmentOf(layout, selectedIds), plan.datasetId) : undefined);
  const removeChosen = () => setLayout(removeShown(layout, [...selectedIds], []));
  const duplicate = () => {
    const chosen = layout.nodes.filter(({ id }) => selectedIds.has(id));
    const at = { x: Math.min(...chosen.map(({ x }) => x)), y: Math.max(...chosen.map((node) => node.y + sizeOf(node, layout).height)) + 40 };
    insertCopy(fragmentOf(layout, selectedIds), at);
  };
  const copySelected = (cut: boolean) => {
    const text = selectionText();
    if (text === undefined) return;
    navigator.clipboard.writeText(text).then(() => cut && removeChosen()).catch(showError);
  };
  usePlannerClipboard({
    onCopy: selectionText,
    onCut: removeChosen,
    onPaste: (text) => {
      const copied = fragmentFromText(text);
      if (!copied) return false;
      if (copied.datasetId !== plan.datasetId) {
        const message = 'Ten fragment pochodzi z innej wersji danych gry. Zmień ją w Ustawieniach, aby go wkleić.';
        useToastStore.getState().show({ tone: 'error', message });
      } else {
        insertCopy(copied.fragment, pointer.current ? flow.screenToFlowPosition(pointer.current) : middle());
      }
      return true;
    },
  });
  usePlannerShortcuts({ undo, redo, selectAll, complete: completeInputs });

  const groupSelected = () => {
    const main = layout.nodes.find(({ id, recipeId }) => recipeId && selectedIds.has(id) && !layout.edges.some((edge) => edge.source === id && selectedIds.has(edge.target)));
    const grouped = addGroup(layout, [...selectedIds], main?.recipeId ? index.recipeName(main.recipeId) : 'Nowa grupa');
    setLayout(grouped.layout);
    view.select(grouped.id);
  };
  const ungroup = () => {
    if (!selectedGroup) return;
    setLayout(removeElements(layout, [selectedGroup.id], []));
    view.select(...selectedGroup.nodeIds);
  };
  const markBuilt = (built: boolean) => setLayout(setBuilt(layout, selectedIds, built));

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

  const elementActions = (): MenuAction[] => {
    const chosen = layout.nodes.filter(({ id }) => selectedIds.has(id));
    const lockable = chosen.filter(isLockable);
    const isLocked = lockable.length > 0 && lockable.every(({ lock }) => lock);
    const hasMachines = chosen.some(({ machineCount }) => machineCount !== undefined);
    return [
      { icon: Wrench, label: 'Uzupełnij składniki', shortcut: 'A', run: () => completeInputs() },
      { icon: WandSparkles, label: 'Uzupełnij osobnym łańcuchem', run: () => completeInputs(false) },
      ...(lockable.length > 0
        ? [{ icon: isLocked ? LockOpen : Lock, label: isLocked ? 'Odblokuj wartość' : 'Zablokuj wartość', run: () => setLayout(setLocked(layout, selectedIds, !isLocked)) }]
        : []),
      ...(hasMachines ? [{ icon: PackageCheck, label: 'Oznacz jako zbudowane', run: () => markBuilt(true) }] : []),
      selectedGroup
        ? { icon: Ungroup, label: 'Rozwiąż grupę', run: ungroup }
        : { icon: Group, label: 'Zgrupuj', run: groupSelected },
      { icon: Copy, label: 'Kopiuj', shortcut: 'Ctrl+C', run: () => copySelected(false) },
      { icon: Scissors, label: 'Wytnij', shortcut: 'Ctrl+X', run: () => copySelected(true) },
      { icon: CopyPlus, label: 'Duplikuj', run: duplicate },
      { icon: Trash2, label: 'Usuń', shortcut: 'Del', danger: true, run: removeChosen },
    ];
  };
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
        needsFitting={!generation.isPending && analysis !== undefined && needsFitting(view.shown, analysis)}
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
            <Panel position="top-left" className={styles.legend}>
              <span>przedmioty</span>
              <span className={styles.legendFluid}>ciecze</span>
              {layout.edges.some((edge) => index.isEnergy(edge.itemId)) && <span className={styles.legendEnergy}>prąd i ciepło</span>}
              <span className={styles.legendCritical}>za mała przepustowość</span>
              {layout.nodes.some(isBus) && <span className={styles.legendBus}>linia main busa: jeden przedmiot na równoległych taśmach</span>}
              {isPartial && <p>Płyty wchodzą tu gotowe. Pieców nie ma na schemacie, ich blueprint znajdziesz w „Przenieś do gry”.</p>}
              <p>
                To schemat połączeń. Prawdziwy układ taśm i maszyn pokaże{' '}
                <button type="button" onClick={() => setOpened(EXPORT)}>
                  Przenieś do gry
                </button>
              </p>
            </Panel>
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
              onGroup={groupSelected}
              onUngroup={ungroup}
              onMarkBuilt={() => markBuilt(true)}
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
          onChoose={(choice) => {
            updatePlan({ ...equipmentOf(choice.plan), targets: choice.plan.targets, power: choice.plan.power });
            generation.mutate({ ...choice, isAdded: false });
          }}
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
          onChoose={(choice) => generation.mutate({ ...choice, isAdded: true })}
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
          onChoose={(choice) => generation.mutate({ ...choice, isAdded: true })}
          onClose={() => setOpened(undefined)}
        />
      )}
      {menuAt && (
        <ContextMenu {...menuAt} actions={menuAt.onCanvas ? canvasActions(menuAt) : elementActions()} onClose={closeMenu} />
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
