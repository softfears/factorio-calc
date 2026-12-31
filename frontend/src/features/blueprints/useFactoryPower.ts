import { useQuery } from '@tanstack/react-query';
import { calculationOf } from '../../hooks/useCalculation';
import { useDesignedPlant } from '../../hooks/usePowerPlants';
import type { ProductionPlan } from '../../types/plan';
import { factoryBook } from '../../utils/factoryBook';

export function useFactoryPower(plan: ProductionPlan, name: string, factory: string | undefined, inParts: boolean, enabled: boolean) {
  const calculation = useQuery({
    ...calculationOf(plan),
    enabled,
    retry: false,
  });
  const demand = calculation.data?.powerPlant;
  const power = plan.power;
  const order = enabled && power && demand && demand.sourceId === power.sourceId && demand.demandWatts > 0 && !calculation.isFetching
    ? { datasetId: plan.datasetId, planetId: plan.planetId, sourceId: power.sourceId, fuelItemId: power.fuelItemId, megawatts: demand.demandWatts / 1e6 }
    : undefined;
  const design = useDesignedPlant(order);
  const plant = order && !design.isPlaceholderData ? design.data?.blueprint : undefined;
  const page = inParts && plant?.book ? plant.book.text : plant?.text;
  const bundle = useQuery({
    queryKey: ['factory-book', name, factory, page],
    enabled: !!factory && !!page,
    queryFn: () => {
      if (!factory || !page) throw new Error('Brakuje strony książki.');
      return factoryBook(name, factory, page);
    },
    retry: false,
    gcTime: 0,
    staleTime: Infinity,
  });
  return { design, plant, order, bundle, calculating: calculation.isFetching, error: calculation.error };
}
