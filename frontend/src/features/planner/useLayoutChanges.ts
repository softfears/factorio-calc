import { useMutation } from '@tanstack/react-query';
import { layoutApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutChange } from '../../types/layout';
import type { SizeOf } from '../../utils/layoutEdit';
import { formatInteger, plural } from '../../utils/format';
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

/** Automatic changes calculated by the backend. An answer is dropped when the drawing changed in the meantime. */
export function useLayoutChanges(sizeOf: SizeOf, onAdded: (nodeIds: string[], suppliedIds: string[]) => void) {
  const { plan, layout, setLayout } = useProjectStore();
  const keep = (changed: FactoryLayout, drawnBefore: FactoryLayout | undefined): boolean => {
    const now = useProjectStore.getState();
    if (now.layout !== drawnBefore || now.plan.planetId !== plan.planetId) {
      say('Schemat zmienił się w trakcie obliczeń. Spróbuj jeszcze raz.', 'info');
      return false;
    }
    setLayout(changed);
    return true;
  };

  const balance = useMutation({
    mutationFn: (drawn: FactoryLayout) => layoutApi.balance(plan, drawn),
    onSuccess: (change, drawn) => {
      const resized = countResized(drawn, change.layout);
      if (resized > 0 && !keep(change.layout, drawn)) return;
      sayConflicts(change);
      if (resized > 0) say(`Dopasowano ${formatInteger(resized)} ${plural(resized, 'element', 'elementy', 'elementów')} schematu.`);
      else if (change.conflicts.length === 0) say('Liczby już do siebie pasują.', 'info');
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

  return {
    isBusy: balance.isPending || completion.isPending,
    balance: () => layout && balance.mutate(layout),
    complete: (completed: Completion) => completion.mutate(completed),
  };
}
