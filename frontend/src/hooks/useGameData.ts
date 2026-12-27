import { queryOptions, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, useContext } from 'react';
import { datasetApi } from '../services/api';
import { useProjectStore } from '../stores/projectStore';
import { showError, useToastStore } from '../stores/toastStore';
import type { GameDataset } from '../types/gameData';
import { GameIndex } from '../utils/gameIndex';
import { emptyPlan, startingPlanet } from '../utils/plan';

const toIndex = (dataset: GameDataset) => new GameIndex(dataset);

export function useDatasets() {
  return useQuery({ queryKey: ['datasets'], queryFn: ({ signal }) => datasetApi.list(signal), staleTime: Infinity });
}

const datasetQuery = (id: string) =>
  queryOptions({
    queryKey: ['datasets', id],
    queryFn: ({ signal }) => datasetApi.get(id, signal),
    staleTime: Infinity,
  });

export function useDataset(id: string) {
  return useQuery({ ...datasetQuery(id), select: toIndex, enabled: id !== '' });
}

/** Moves the open project to another game version with the targets that exist there. */
export function useDatasetChange() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: async (id: string) => {
      const { items, planets } = await client.fetchQuery(datasetQuery(id));
      const known = new Set(items.map((item) => item.id));
      const { plan, changeDataset } = useProjectStore.getState();
      const targets = plan.targets.filter((target) => known.has(target.itemId));
      changeDataset({ ...emptyPlan(id), planetId: startingPlanet(planets), targets });
      return plan.targets.length - targets.length;
    },
    onSuccess: (dropped) => {
      if (dropped > 0) {
        const message = `Usunięto cele, których nie ma w tej wersji gry: ${dropped}.`;
        useToastStore.getState().show({ tone: 'info', message });
      }
    },
    onError: showError,
  });
}

export const GameIndexContext = createContext<GameIndex | null>(null);

/** Data of the game version used by the open project. */
export function useGameIndex(): GameIndex {
  const index = useContext(GameIndexContext);
  if (!index) throw new Error('useGameIndex must be used inside GameIndexContext');
  return index;
}
