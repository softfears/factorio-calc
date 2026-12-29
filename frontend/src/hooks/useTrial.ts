import { useMutation, useQuery } from '@tanstack/react-query';
import { trialApi } from '../services/api';
import { useTrialStore } from '../stores/trialStore';
import type { ExportedBlueprint } from '../types/blueprint';
import type { ProductionPlan } from '../types/plan';
import type { Supply, TrialStatus } from '../types/trial';

const CHECK_EVERY_MS = 1500;

export const isOver = ({ stage }: TrialStatus) => stage === 'DONE' || stage === 'FAILED';

/** The last trial of a blueprint in the game, how it goes, and ways to start and stop it. */
export function useTrial() {
  const { trial, remember } = useTrialStore();
  const status = useQuery({
    queryKey: ['trials', trial?.id],
    queryFn: ({ signal }) => trialApi.get(trial?.id ?? '', signal),
    enabled: trial !== undefined,
    retry: false,
    refetchInterval: ({ state }) => (state.data && !isOver(state.data) ? CHECK_EVERY_MS : false),
  });
  /** Only one is needed at a time, so a new one takes the place of the old. */
  const drop = async () => {
    remember(undefined);
    if (trial) await trialApi.stop(trial.id);
  };
  const start = useMutation({
    mutationFn: async ({ plan, exported, supply }: { plan: ProductionPlan; exported: ExportedBlueprint; supply: Supply }) => {
      await drop();
      const { id } = await trialApi.start(plan, exported, supply);
      remember({ id, text: exported.text, supply });
    },
  });
  const stop = useMutation({ mutationFn: drop });
  return { trial, status, start, stop };
}
