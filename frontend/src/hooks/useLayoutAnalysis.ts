import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { layoutApi } from '../services/api';
import { useProjectStore } from '../stores/projectStore';
import type { FactoryLayout } from '../types/layout';
import { withoutBusChoices } from '../utils/bus';
import { useDebounced } from './useDebounced';

const EDIT_PAUSE_MS = 250;
const EMPTY: FactoryLayout = { nodes: [], edges: [] };

/** Positions, groups and notes for the builder do not affect the flow, so changing them must not start a new analysis. */
function withoutPositions({ nodes, edges }: FactoryLayout): FactoryLayout {
  return { nodes: nodes.map((node) => ({ ...node, x: 0, y: 0, lock: undefined, builtCount: undefined })), edges };
}

export function useLayoutAnalysis() {
  const plan = useProjectStore((state) => state.plan);
  const layout = useProjectStore((state) => state.layout) ?? EMPTY;
  const input = useDebounced(
    useMemo(() => ({ plan: withoutBusChoices(plan), layout: withoutPositions(layout) }), [plan, layout]),
    EDIT_PAUSE_MS,
  );
  const hasNodes = layout.nodes.length > 0;
  const query = useQuery({
    queryKey: ['layout-analysis', input],
    queryFn: ({ signal }) => layoutApi.analyze(input.plan, input.layout, signal),
    enabled: hasNodes && input.layout.nodes.length > 0,
    placeholderData: keepPreviousData,
    staleTime: Infinity,
  });
  return { analysis: hasNodes ? query.data : undefined, error: hasNodes ? query.error : null };
}
