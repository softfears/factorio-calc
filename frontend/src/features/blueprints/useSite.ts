import { useQuery } from '@tanstack/react-query';
import { useState } from 'react';
import { useBase } from '../../hooks/useWorlds';
import { worldApi } from '../../services/api';
import type { ExportedBlueprint } from '../../types/blueprint';
import type { BaseReference } from '../../types/project';
import type { Place } from '../../types/world';

interface Wanted {
  base: BaseReference | undefined;
  /** Nothing while the factory is being laid out again. */
  exported: ExportedBlueprint | undefined;
  /** Changes with every new layout. */
  exportedAt: number;
  name: string;
  flooringId?: string;
}

/** Room for the exported factory beside the player's base, and the blueprint that lands exactly there. */
export function useSite({ base, exported, exportedAt, name, flooringId }: Wanted) {
  const summary = useBase(base).data;
  const [isBeside, setIsBeside] = useState(true);
  const [withBase, setWithBase] = useState(false);
  const [chosen, setChosen] = useState<Place>();
  const isPossible = base !== undefined && summary?.hasTerrain === true && exported?.copies === 1;
  const placing = useQuery({
    queryKey: ['placement', base, exportedAt, name, withBase, withBase ? flooringId : undefined, chosen],
    queryFn: ({ signal }) => {
      if (!base || !exported) throw new Error('Nie ma czego postawić.');
      const at = chosen && { x: Math.round(chosen.x), y: Math.round(chosen.y) };
      return worldApi.place(base.worldId, { surface: base.surface, name, text: exported.text, withBase, flooringId, ...at }, signal);
    },
    enabled: isPossible && isBeside,
    retry: false,
    gcTime: 0,
    staleTime: Infinity,
    placeholderData: (previous) => previous,
  });
  return {
    summary,
    /** There is a base, and its surroundings are known. */
    isPossible,
    isBeside,
    setIsBeside,
    withBase,
    setWithBase,
    chosen,
    setChosen,
    placement: isPossible && isBeside && !placing.error ? placing.data : undefined,
    /** The blueprint does not match the last change yet. */
    isWaiting: isPossible && isBeside && (placing.isPending || placing.isPlaceholderData),
    error: isPossible && isBeside ? placing.error : null,
  };
}

export type Site = ReturnType<typeof useSite>;
