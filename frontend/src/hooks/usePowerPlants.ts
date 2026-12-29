import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { powerPlantApi, worldApi } from '../services/api';
import type { PlantOrder } from '../types/powerPlant';

/** Electricity that the factories of an uploaded world need. */
export function usePowerNeed(worldId: string) {
  return useQuery({ queryKey: ['worlds', worldId, 'power'], queryFn: ({ signal }) => worldApi.power(worldId, signal), staleTime: Infinity });
}

/** Power plants that the program can lay out in this version of the game. */
export function usePlantChoices(datasetId: string) {
  return useQuery({ queryKey: ['power-plant-choices', datasetId], queryFn: ({ signal }) => powerPlantApi.choices(datasetId, signal), staleTime: Infinity });
}

/** The blueprint of the ordered plant; the last one stays in sight until the next is ready. */
export function useDesignedPlant(order: PlantOrder | undefined) {
  return useQuery({
    queryKey: ['power-plant', order],
    queryFn: ({ signal }) => powerPlantApi.design(order as PlantOrder, signal),
    enabled: order !== undefined,
    retry: false,
    staleTime: Infinity,
    gcTime: 60_000,
    placeholderData: keepPreviousData,
  });
}
