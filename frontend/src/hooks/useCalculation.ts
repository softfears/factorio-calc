import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { calculationApi } from '../services/api';
import { useProjectStore } from '../stores/projectStore';
import type { ProductionPlan } from '../types/plan';
import { withoutBusChoices } from '../utils/bus';
import { hasGoals } from '../utils/plan';
import { useDebounced } from './useDebounced';

const TYPING_PAUSE_MS = 200;

/** Result for any plan. The previous result stays on screen while a new one is calculated. */
export function useCalculationOf(plan: ProductionPlan) {
  const settledPlan = useDebounced(plan, TYPING_PAUSE_MS);
  const isPlanned = hasGoals(plan);
  const query = useQuery({
    queryKey: ['calculation', withoutBusChoices(settledPlan)],
    queryFn: ({ signal }) => calculationApi.calculate(settledPlan, signal),
    enabled: isPlanned && hasGoals(settledPlan),
    placeholderData: keepPreviousData,
    staleTime: Infinity,
  });
  const result = isPlanned && query.data?.datasetId === plan.datasetId ? query.data : undefined;
  return { result, error: isPlanned ? query.error : null, isUpdating: isPlanned && (query.isFetching || plan !== settledPlan), isPlanned };
}

/** Result for the open project's plan. */
export function useCalculation() {
  return useCalculationOf(useProjectStore((state) => state.plan));
}
