import { useMutation } from '@tanstack/react-query';
import { useGameIndex } from '../../hooks/useGameData';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutChange } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import type { SizeOf } from '../../utils/layoutEdit';
import { formatInteger, plural } from '../../utils/format';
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

function sayConflicts({ conflicts }: LayoutChange) {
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

const NAMED_AT_ONCE = 3;

/** Production stages that got the most new machines, e.g. "Iron plate +20". */
function mostGrown(before: FactoryLayout, after: FactoryLayout, nameOf: (recipeId: string) => string): string {
  const growth = new Map<string, number>();
  const count = ({ nodes }: FactoryLayout, sign: number) =>
    nodes.forEach(({ recipeId, machineCount = 0 }) => recipeId && growth.set(recipeId, (growth.get(recipeId) ?? 0) + sign * machineCount));
  count(after, 1);
  count(before, -1);
  const grown = [...growth].filter(([, machines]) => machines > 0).sort((a, b) => b[1] - a[1]);
  return grown.slice(0, NAMED_AT_ONCE).map(([recipeId, machines]) => `${nameOf(recipeId)} +${formatInteger(machines)}`).join(', ');
}

function sayOptimized(before: FactoryLayout, after: FactoryLayout, nameOf: (recipeId: string) => string) {
  const [old, now] = [totals(before), totals(after)];
  const [machines, lines] = [now.machines - old.machines, now.lines - old.lines];
  const added = [
    ...(machines > 0 ? [`${formatInteger(machines)} ${plural(machines, 'maszynę', 'maszyny', 'maszyn')}`] : []),
    ...(lines > 0 ? [`${formatInteger(lines)} ${plural(lines, 'linię', 'linie', 'linii')} taśm lub rur`] : []),
  ];
  const grown = mostGrown(before, after, nameOf);
  say(added.length > 0 ? `Dołożono ${added.join(' i ')}.${grown && ` Najwięcej: ${grown}.`}` : 'Dopasowano liczbę maszyn i taśm.');
}

/** Automatic changes calculated by the backend. An answer is dropped when the drawing changed in the meantime. */
export function useLayoutChanges(sizeOf: SizeOf, onAdded: (nodeIds: string[], suppliedIds: string[]) => void) {
  const index = useGameIndex();
  const { plan, layout, setLayout, updatePlan } = useProjectStore();
  const keep = (changed: FactoryLayout, drawnBefore: FactoryLayout | undefined): boolean => {
    const now = useProjectStore.getState();
    if (now.layout !== drawnBefore || now.plan.planetId !== plan.planetId) {
      say('Schemat zmienił się w trakcie obliczeń. Spróbuj jeszcze raz.', 'info');
      return false;
    }
    setLayout(changed);
    return true;
  };

  /** The fewest machines that still reach the targets. Some of them wait for ingredients from time to time. */
  const shrinking = useMutation({
    mutationFn: (drawn: FactoryLayout) => layoutApi.balance(plan, drawn),
    onSuccess: (change, drawn) => {
      const resized = countResized(drawn, change.layout);
      if (resized > 0 && !keep(change.layout, drawn)) return;
      sayConflicts(change);
      const removed = totals(drawn).machines - totals(change.layout).machines;
      if (removed > 0) say(`Usunięto ${formatInteger(removed)} ${plural(removed, 'maszynę', 'maszyny', 'maszyn')} zapasu. Cele zostają osiągnięte.`);
      else if (change.conflicts.length === 0) say('Fabryka ma już najmniej maszyn, ile się da.', 'info');
    },
    onError: showError,
  });

  const optimization = useMutation({
    mutationFn: (drawn: FactoryLayout) => layoutApi.optimize(plan, drawn),
    onSuccess: (change, drawn) => {
      const isChanged = change.addedNodeIds.length > 0 || change.layout.edges.length > drawn.edges.length || countResized(drawn, change.layout) > 0;
      if (isChanged && !keep(placeAdded(change.layout, change.addedNodeIds, sizeOf), drawn)) return;
      sayConflicts(change);
      if (isChanged) sayOptimized(shownLayout(drawn), shownLayout(change.layout), (recipeId) => index.recipeName(recipeId));
      else if (change.conflicts.length === 0) say('Fabryka jest już dopasowana. Nie trzeba nic dokładać.', 'info');
    },
    onError: showError,
  });

  const completion = useMutation({
    mutationFn: async ({ layout: drawn, nodeIds, reuse }: Completion) => ({
      change: await layoutApi.complete(plan, drawn, nodeIds, reuse),
      before: layout,
    }),
    onSuccess: ({ change, before }, { layout: drawn, nodeIds }) => {
      const isJoined = change.layout.edges.length > drawn.edges.length;
      if (!isJoined) return say('Wszystkie składniki mają już źródło.', 'info');
      // An end point drawn for a new chain is as new as its suppliers.
      const old = new Set(before?.nodes.map(({ id }) => id));
      const fresh = change.layout.nodes.filter(({ id }) => !old.has(id)).map(({ id }) => id);
      const end = drawn.nodes.find(({ id }) => !old.has(id));
      if (!keep(placeAdded(change.layout, fresh, sizeOf, end), before)) return;
      sayConflicts(change);
      const added = change.addedNodeIds.length;
      say(added > 0 ? `Dodano ${formatInteger(added)} ${plural(added, 'element', 'elementy', 'elementów')}.` : 'Podłączono do istniejącej produkcji.');
      onAdded(fresh, nodeIds);
    },
    onError: showError,
  });

  const beltChange = useMutation({
    mutationFn: ({ drawn, beltId }: { drawn: FactoryLayout; beltId: string }) => layoutApi.changeBelts(plan, drawn, beltId),
    onSuccess: (changed, { drawn, beltId }) => {
      if (!keep(changed, drawn)) return;
      // What is drawn later gets the same belts.
      updatePlan({ logistics: { ...useProjectStore.getState().plan.logistics, beltId } });
      const [before, after] = [totals(drawn).lines, totals(changed).lines];
      const count = before === after ? '' : ` Linii na schemacie: ${formatInteger(before)} → ${formatInteger(after)}.`;
      say(`Cała fabryka ma teraz ${index.itemName(beltId)}.${count}`);
    },
    onError: showError,
  });

  /** Another arrangement or other beacons make the laboratories faster or slower, so their number follows. The rest of the drawing stays. */
  const laboratoryChange = useMutation({
    mutationFn: ({ drawn, chosen }: { drawn: FactoryLayout; chosen: ProductionPlan }) => layoutApi.balance(chosen, drawn),
    onSuccess: (change, { chosen }) => {
      const now = useProjectStore.getState();
      // The user has changed something else since then, and that answer is on its way.
      if (now.plan !== chosen || !now.layout) return;
      const resized = withLaboratoriesOf(now.layout, change.layout);
      if (countResized(now.layout, resized) > 0) setLayout(resized);
    },
    onError: showError,
  });

  return {
    isBusy: beltChange.isPending || shrinking.isPending || completion.isPending || optimization.isPending || laboratoryChange.isPending,
    shrink: () => layout && shrinking.mutate(layout),
    changeBelts: (beltId: string) => layout && beltChange.mutate({ drawn: layout, beltId }),
    arrangeLaboratories: (changed: ProductionPlan) => {
      updatePlan(changed);
      if (layout) laboratoryChange.mutate({ drawn: layout, chosen: useProjectStore.getState().plan });
    },
    optimize: () => layout && optimization.mutate(layout),
    complete: (completed: Completion) => completion.mutate(completed),
  };
}
