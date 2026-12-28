import { useMutation } from '@tanstack/react-query';
import { useState } from 'react';
import { ConfirmDialog } from '../../components/Dialog';
import { useGameIndex } from '../../hooks/useGameData';
import { routeHref } from '../../hooks/useRoute';
import { worldApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { Finding, PlannedWorld, SurfaceReview } from '../../types/world';
import { arrangeNew } from './arrangeNew';

/** What missing product to plan, with items that the factory can already give. */
export type Extension = Pick<Finding, 'items' | 'perMinute' | 'spare'>;

/** The item that new production should make, if this finding asks for any. */
export const isExtension = ({ kind, items, perMinute = 0 }: Finding) =>
  (kind === 'TOO_FEW_MACHINES' || kind === 'NOT_PRODUCED') && items.length > 0 && perMinute > 0;

interface Request {
  surface: SurfaceReview;
  /** Without it the whole factory is drawn as it stands. */
  extension?: Extension;
}

/** Moves a factory from the world to the planner as a new project. Asks first when that would lose unsaved work. */
export function useOpenInPlanner(worldId: string, worldName: string) {
  const index = useGameIndex();
  const isDirty = useProjectStore((state) => state.dirty);
  const [waiting, setWaiting] = useState<Request>();

  const show = ({ plan, layout, warnings }: PlannedWorld, { surface, extension }: Request) => {
    const { startNew, describe, updatePlan, setLayout } = useProjectStore.getState();
    startNew(plan.datasetId);
    // How to smelt is a question of its own, so it stays open.
    const settings = { ...plan, smelting: undefined };
    const [itemId] = extension?.items ?? [];
    if (extension && itemId) {
      describe(`${worldName}: ${index.itemName(itemId)}`, `Rozbudowa fabryki ze świata „${worldName}”.`);
      const amount = Number((extension.perMinute ?? 0).toPrecision(4));
      updatePlan({ ...settings, targets: [{ itemId, amount, unit: 'PER_MINUTE' }], importedItems: extension.spare });
      window.location.hash = routeHref('planner', 'schemat');
      return;
    }
    const place = index.planets.get(surface.planetId ?? '')?.name ?? surface.name;
    describe(`${worldName}: ${place}`, `Fabryka odczytana ze świata „${worldName}”.`);
    updatePlan(settings);
    if (layout) setLayout(arrangeNew(layout, plan, index));
    warnings.forEach((message) => useToastStore.getState().show({ tone: 'info', message }));
    window.location.hash = routeHref('planner');
  };
  const load = useMutation({
    mutationFn: ({ surface, extension }: Request) => worldApi.plan(worldId, surface.index, extension === undefined),
    onSuccess: show,
    onError: showError,
  });
  const open = (request: Request) => (isDirty ? setWaiting(request) : load.mutate(request));

  const dialog = waiting && (
    <ConfirmDialog
      title="Porzucić niezapisane zmiany?"
      confirmLabel="Porzuć zmiany"
      danger
      onConfirm={() => load.mutate(waiting)}
      onClose={() => setWaiting(undefined)}
    >
      Fabryka ze świata otworzy się jako nowy projekt. Obecny ma zmiany, których nie zapisano, i nie da się ich potem odzyskać.
    </ConfirmDialog>
  );
  return { open, isLoading: load.isPending, dialog };
}
