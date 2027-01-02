import { useQuery } from '@tanstack/react-query';
import { useGameIndex } from '../../../hooks/useGameData';
import type { ExportedBlueprint, ExportedFactory } from '../../../types/blueprint';
import { appendPages } from '../../../utils/factoryBook';
import { productionBlock, productionText } from './productionBlock';

export function useRecyclerBook(factory: ExportedFactory, exported?: ExportedBlueprint, text?: string) {
  const index = useGameIndex();
  const omitted = index.dataset.variant === 'SPACE_AGE'
    ? exported?.omissions.filter(o => o.reason === 'NEEDS_SORTING' && o.machineId === 'recycler') ?? []
    : [];
  const pages = omitted.flatMap(o => {
    const node = factory.layout.nodes.find(n => n.id === o.nodeId);
    const recipe = factory.plan.recipeSetups[o.recipeId];
    const defaults = factory.plan.machineSetups[o.machineId];
    const setup = {
      qualityId: node?.setup?.qualityId ?? recipe?.qualityId ?? defaults?.qualityId,
      modules: node?.setup?.modules ?? recipe?.modules ?? defaults?.modules,
      beacons: node?.setup?.beacons ?? recipe?.beacons ?? defaults?.beacons,
    };
    const quality = setup.modules?.some(m => (index.modules.get(m.moduleId)?.effects.quality ?? 0) > 0);
    const block = productionBlock(index, { ...o, setup, qualityChance: quality ? 1 : 0 });
    if (!block) return [];
    block.blueprint.label += ' × ' + o.count;
    return [block];
  });
  const needed = !!text && pages.length > 0;
  const bundle = useQuery({
    queryKey: ['recycler-book', needed ? text : null, factory.name, pages],
    queryFn: async () => {
      if (!text) throw new Error('Brak fabryki.');
      return appendPages(factory.name, text, await Promise.all(pages.map(productionText)));
    },
    enabled: needed,
    retry: false,
    staleTime: Infinity,
    gcTime: 0,
  });
  return { needed, bundle };
}
