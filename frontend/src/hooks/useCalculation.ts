import { keepPreviousData, queryOptions, useQueries, useQuery } from '@tanstack/react-query';
import { calculationApi } from '../services/api';
import type { ProductionPlan } from '../types/plan';
import { withoutBusChoices } from '../utils/bus';
import { hasGoals } from '../utils/plan';
import { useDebounced } from './useDebounced';
import { useOwnedPlan } from './useOwnedPlan';

const TYPING_PAUSE_MS = 200;

export const calculationOf = (plan: ProductionPlan) =>
  queryOptions({
    queryKey: ['calculation', withoutBusChoices(plan)],
    queryFn: ({ signal }) => calculationApi.calculate(plan, signal),
    staleTime: Infinity,
  });

/** Results for several plans that are built together; nothing until all of them are there. */
export function useCalculationsOf(plans: ProductionPlan[]) {
  const settledPlans = useDebounced(plans, TYPING_PAUSE_MS);
  const queries = useQueries({ queries: settledPlans.map(calculationOf) });
  const results = queries.flatMap(({ data }) => data ?? []);
  return { results: results.length === settledPlans.length ? results : [], isUpdating: plans !== settledPlans || queries.some(({ isFetching }) => isFetching) };
}

/** Result for any plan. The previous result stays on screen while a new one is calculated. */
export function useCalculationOf(plan: ProductionPlan) {
  const settledPlan = useDebounced(plan, TYPING_PAUSE_MS);
  const isPlanned = hasGoals(plan);
  const query = useQuery({
    ...calculationOf(settledPlan),
    enabled: isPlanned && hasGoals(settledPlan),
    placeholderData: keepPreviousData,
  });
  const result = isPlanned && query.data?.datasetId === plan.datasetId ? query.data : undefined;
  return { result, error: isPlanned ? query.error : null, isUpdating: isPlanned && (query.isFetching || plan !== settledPlan), isPlanned };
}

/** Result for the open project's plan. */
export function useCalculation() {
  return useCalculationOf(useOwnedPlan());
}
