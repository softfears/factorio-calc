import { useProjectStore } from '../stores/projectStore';
import type { DisplayUnit } from '../utils/format';
import { useGameIndex } from './useGameData';

/** Unit in which the flow of an item is shown: the one of the project, or megawatts for electricity and heat. */
export function useUnitOf(): (itemId: string) => DisplayUnit {
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  return (itemId) => (index.isEnergy(itemId) ? 'MEGAWATTS' : unit);
}
