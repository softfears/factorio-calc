import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { worldApi } from '../services/api';
import { showError } from '../stores/toastStore';
import type { WorldStatus } from '../types/world';

const WORLDS = ['worlds'];
const CHECK_EVERY_MS = 1500;

export const isBeingRead = ({ stage }: WorldStatus) => stage !== 'DONE' && stage !== 'FAILED';

/** Uploaded worlds, the newest first. Asks again as long as one of them is being read. */
export function useWorlds() {
  return useQuery({
    queryKey: WORLDS,
    queryFn: ({ signal }) => worldApi.list(signal),
    refetchInterval: ({ state }) => (state.data?.some(isBeingRead) ? CHECK_EVERY_MS : false),
  });
}

export function useWorldActions() {
  const client = useQueryClient();
  const refresh = () => client.invalidateQueries({ queryKey: WORLDS, exact: true });
  const add = useMutation({ mutationFn: worldApi.add, onSuccess: refresh });
  const remove = useMutation({ mutationFn: worldApi.remove, onSuccess: refresh, onError: showError });
  return { add, remove };
}

export function useWorldReview(id: string) {
  return useQuery({ queryKey: [...WORLDS, id, 'review'], queryFn: ({ signal }) => worldApi.review(id, signal), staleTime: Infinity });
}

export function useWorldMap(id: string) {
  return useQuery({ queryKey: [...WORLDS, id, 'map'], queryFn: ({ signal }) => worldApi.map(id, signal), staleTime: Infinity });
}
