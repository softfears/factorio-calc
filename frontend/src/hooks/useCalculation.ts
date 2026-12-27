import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { calculationApi } from '../services/api';
import { useProjectStore } from '../stores/projectStore';
import { useDebounced } from './useDebounced';

const TYPING_PAUSE_MS = 200;

/** Result for the open project's plan. The previous result stays on screen while a new one is calculated. */
export function useCalculation() {
  const plan = useProjectStore((state) => state.plan);
  const settledPlan = useDebounced(plan, TYPING_PAUSE_MS);
  const hasTargets = plan.targets.length > 0;
  const query = useQuery({
    queryKey: ['calculation', settledPlan],
    queryFn: ({ signal }) => calculationApi.calculate(settledPlan, signal),
    enabled: hasTargets && settledPlan.targets.length > 0,
    placeholderData: keepPreviousData,
    staleTime: Infinity,
  });
  const result = hasTargets && query.data?.datasetId === plan.datasetId ? query.data : undefined;
  return { result, error: hasTargets ? query.error : null, isUpdating: hasTargets && (query.isFetching || plan !== settledPlan), hasTargets };
}
