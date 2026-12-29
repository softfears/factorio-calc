import { useMemo } from 'react';
import { useProjectStore } from '../stores/projectStore';
import type { ProductionPlan } from '../types/plan';
import { withinModuleLevel } from '../utils/moduleChoice';
import { useGameIndex } from './useGameData';

/** The open project's plan with no better modules than the player has, also in projects saved before the level reached all of them. */
export function useOwnedPlan(): ProductionPlan {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  return useMemo(() => withinModuleLevel(plan, index), [plan, index]);
}
