import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { useGameIndex } from '../../hooks/useGameData';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutChange } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import type { SizeOf } from '../../utils/layoutEdit';
import { formatInteger, plural } from '../../utils/format';
import { optimizationReport, type OptimizationReport } from '../../utils/optimizationReport';
import { withLaboratoriesOf } from '../../utils/research';
import { shownLayout } from '../../utils/smeltingGroup';
import { placeAdded } from '../../utils/placement';

interface Completion {
  layout: FactoryLayout;
  nodeIds: string[];
  /** Takes items from elements that already make them. */
  reuse: boolean;
}

const say = (message: string, tone: 'info' | 'success' | 'error' = 'success') => useToastStore.getState().show({ tone, message });

export function sayConflicts({ conflicts }: Pick<LayoutChange, 'conflicts'>) {
  const [first] = conflicts;
  if (!first) return;
  const more = conflicts.length - 1;
  say(more > 0 ? `${first.message} Podobnych sprzeczności: ${formatInteger(more)}.` : first.message, 'error');
}

const sizes = ({ nodes, edges }: FactoryLayout) =>
  new Map<string, string>([
    ...nodes.map(({ id, machineCount, lines }) => [id, `${machineCount}/${lines}`] as const),
    ...edges.map(({ id, lines }) => [id, String(lines)] as const),
  ]);

function countResized(before: FactoryLayout, after: FactoryLayout): number {
  const old = sizes(before);
  return [...sizes(after)].filter(([id, size]) => old.get(id) !== size).length;
}

/** Machines and parallel lines in the whole drawing. */
const totals = ({ nodes, edges }: FactoryLayout) => ({
  machines: nodes.reduce((sum, { machineCount = 0 }) => sum + machineCount, 0),
  lines: [...nodes, ...edges].reduce((sum, { lines = 0 }) => sum + lines, 0),
});

/** Automatic changes calculated by the backend. An answer is dropped when the drawing changed in the meantime. */
export function useLayoutChanges(sizeOf: SizeOf, onAdded: (nodeIds: string[], suppliedIds: string[]) => void) {
  const index = useGameIndex();
  const { plan, layout, setLayout, updatePlan } = useProjectStore();
  const capture = () => ({ workspace: useProjectStore.getState().workspace, plan });
  const keep = (changed: FactoryLayout, drawnBefore: FactoryLayout | undefined, started: ReturnType<typeof capture> | undefined, change?: Partial<ProductionPlan>): boolean => {
    const now = useProjectStore.getState();
    if (!started || now.workspace !== started.workspace || now.layout !== drawnBefore || now.plan !== started.plan) {
      say('Schemat zmienił się w trakcie obliczeń. Spróbuj jeszcze raz.', 'info');
      return false;
    }
    setLayout(changed, change);
    return true;
  };

  /** The fewest machines that still reach the targets. Some of them wait for ingredients from time to time. */
  const shrinking = useMutation({
    mutationFn: (drawn: FactoryLayout) => layoutApi.balance(plan, drawn),
    onMutate: capture,
    onSuccess: (change, drawn, started) => {
      const resized = countResized(drawn, change.layout);
      if (resized > 0 && !keep(change.layout, drawn, started)) return;
      sayConflicts(change);
      const removed = totals(drawn).machines - totals(change.layout).machines;
      if (removed > 0) say(`Usunięto ${formatInteger(removed)} ${plural(removed, 'maszynę', 'maszyny', 'maszyn')} zapasu. Cele zostają osiągnięte.`);
      else if (change.conflicts.length === 0) say('Fabryka ma już najmniej maszyn, ile się da.', 'info');
    },
    onError: showError,
  });

  const [report, setReport] = useState<OptimizationReport>();
  const optimization = useMutation({
    mutationFn: async (drawn: FactoryLayout) => {
      const [before, change] = await Promise.all([layoutApi.analyze(plan, drawn), layoutApi.optimize(plan, drawn)]);
      return { change, before, after: await layoutApi.analyze(plan, change.layout) };
    },
    onMutate: capture,
    onSuccess: ({ change, before, after }, drawn, started) => {
      const isChanged = change.addedNodeIds.length > 0 || change.layout.edges.length > drawn.edges.length || countResized(drawn, change.layout) > 0;
      if (isChanged && !keep(placeAdded(change.layout, change.addedNodeIds, sizeOf), drawn, started)) return;
      if (isChanged) {
        const shown = [shownLayout(drawn), shownLayout(change.layout)] as const;
        setReport(optimizationReport({ layout: shown[0], analysis: before }, { layout: shown[1], analysis: after }, change.conflicts));
      } else if (change.conflicts.length > 0) {
        sayConflicts(change);
        if (drawn.nodes.some(({ lock }) => lock)) say('Liczby wpisane ręcznie są zablokowane. Kliknij kłódkę na elemencie, żeby program mógł je zmienić.', 'info');
      } else say('Fabryka jest już dopasowana. Nie trzeba nic dokładać.', 'info');
    },
    onError: showError,
  });

  const completion = useMutation({
    mutationFn: async ({ layout: drawn, nodeIds, reuse }: Completion) => ({
      change: await layoutApi.complete(plan, drawn, nodeIds, reuse),
      before: layout,
    }),
    onMutate: capture,
    onSuccess: ({ change, before }, { layout: drawn, nodeIds }, started) => {
      const isJoined = change.layout.edges.length > drawn.edges.length;
      if (!isJoined) return say('Wszystkie składniki mają już źródło.', 'info');
      // An end point drawn for a new chain is as new as its suppliers.
      const old = new Set(before?.nodes.map(({ id }) => id));
      const fresh = change.layout.nodes.filter(({ id }) => !old.has(id)).map(({ id }) => id);
      const end = drawn.nodes.find(({ id }) => !old.has(id));
      if (!keep(placeAdded(change.layout, fresh, sizeOf, end), before, started)) return;
      sayConflicts(change);
      const added = change.addedNodeIds.length;
      say(added > 0 ? `Dodano ${formatInteger(added)} ${plural(added, 'element', 'elementy', 'elementów')}.` : 'Podłączono do istniejącej produkcji.');
      onAdded(fresh, nodeIds);
    },
    onError: showError,
  });

  const beltChange = useMutation({
    mutationFn: ({ drawn, beltId }: { drawn: FactoryLayout; beltId: string }) => layoutApi.changeBelts(plan, drawn, beltId),
    onMutate: capture,
    onSuccess: (changed, { drawn, beltId }, started) => {
      // The drawing and default belt are a single undoable operation.
      if (!keep(changed, drawn, started, { logistics: { ...started?.plan.logistics, beltId } })) return;
      const [before, after] = [totals(drawn).lines, totals(changed).lines];
      const count = before === after ? '' : ` Linii na schemacie: ${formatInteger(before)} → ${formatInteger(after)}.`;
      say(`Cała fabryka ma teraz ${index.itemName(beltId)}.${count}`);
    },
    onError: showError,
  });

  /** Another arrangement or other beacons make the laboratories faster or slower, so their number follows. The rest of the drawing stays. */
  const laboratoryChange = useMutation({
    mutationFn: ({ drawn, chosen }: { drawn: FactoryLayout; chosen: ProductionPlan }) => layoutApi.balance(chosen, drawn),
    onMutate: capture,
    onSuccess: (change, { chosen, drawn }, started) => {
      keep(withLaboratoriesOf(drawn, change.layout), drawn, started, chosen);
    },
    onError: showError,
  });

  return {
    isBusy: beltChange.isPending || shrinking.isPending || completion.isPending || optimization.isPending || laboratoryChange.isPending,
    shrink: () => layout && shrinking.mutate(layout),
    changeBelts: (beltId: string) => layout && beltChange.mutate({ drawn: layout, beltId }),
    arrangeLaboratories: (changed: ProductionPlan) => {
      if (layout) laboratoryChange.mutate({ drawn: layout, chosen: changed });
      else updatePlan(changed);
    },
    optimize: () => layout && optimization.mutate(layout),
    /** What the last optimization did, until the player has read it. */
    report,
    closeReport: () => setReport(undefined),
    complete: (completed: Completion) => completion.mutate(completed),
  };
}
