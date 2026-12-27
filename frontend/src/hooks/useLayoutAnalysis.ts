import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useMemo } from 'react';
import { layoutApi } from '../services/api';
import { useProjectStore } from '../stores/projectStore';
import type { FactoryLayout } from '../types/layout';
import { useDebounced } from './useDebounced';

const EDIT_PAUSE_MS = 250;
const EMPTY: FactoryLayout = { nodes: [], edges: [] };

/** Positions do not affect the flow, so moving a node must not start a new analysis. */
function withoutPositions(layout: FactoryLayout): FactoryLayout {
  return { ...layout, nodes: layout.nodes.map((node) => ({ ...node, x: 0, y: 0 })) };
}

export function useLayoutAnalysis() {
  const plan = useProjectStore((state) => state.plan);
  const layout = useProjectStore((state) => state.layout) ?? EMPTY;
  const input = useDebounced(
    useMemo(() => ({ plan, layout: withoutPositions(layout) }), [plan, layout]),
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
