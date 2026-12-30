import { useMutation, useQuery } from '@tanstack/react-query';
import { useEffect } from 'react';
import { repairApi } from '../services/api';
import { useRepairStore } from '../stores/repairStore';
import { useTrialStore } from '../stores/trialStore';
import type { ExportedBlueprint, ExportedFactory } from '../types/blueprint';
import type { RepairChanges, RepairStatus } from '../types/repair';
import type { Supply } from '../types/trial';

const CHECK_EVERY_MS = 1500;

const isOver = ({ stage }: RepairStatus) => stage === 'DONE' || stage === 'FAILED';

const changesOf = ({ plan, style }: ExportedFactory): RepairChanges => ({
  reinforcement: plan.reinforcement ?? { machines: {}, belts: {} },
  ...(style === 'CITY_BLOCKS' ? { cityBlockSize: plan.logistics.cityBlockSize } : { compactness: plan.logistics.compactness }),
});

/**
 * The last repair of a factory, how it goes, and ways to start and stop it.
 *
 * @param onRepaired gets the better factory as soon as it is there
 */
export function useRepair(factory: ExportedFactory, onRepaired: (changes: RepairChanges, blueprint: ExportedBlueprint) => void) {
  const { repair, remember } = useRepairStore();
  const { trial, remember: rememberTrial } = useTrialStore();
  const status = useQuery({
    queryKey: ['repairs', repair?.id],
    queryFn: ({ signal }) => repairApi.get(repair?.id ?? '', signal),
    enabled: repair !== undefined && !repair.finished,
    retry: false,
    refetchInterval: ({ state }) => (state.data && !isOver(state.data) ? CHECK_EVERY_MS : false),
  });
  const key = JSON.stringify(factory);
  const isOther = repair !== undefined && !repair.finished && repair.factory !== key;
  const drop = async () => {
    remember(undefined);
    if (repair && !repair.finished) await repairApi.stop(repair.id);
  };
  const start = useMutation({
    mutationFn: async (supply: Supply) => {
      await drop();
      const { id } = await repairApi.start(factory, supply, trial?.id);
      // The repair has taken it over.
      rememberTrial(undefined);
      remember({ id, factory: key, supply, before: changesOf(factory) });
    },
  });
  const stop = useMutation({ mutationFn: drop });
  const { mutate: take, error: takeError } = useMutation({
    mutationFn: async (finished: RepairStatus) => {
      const { outcome } = finished;
      if (!repair || !outcome) return;
      const blueprint = await repairApi.blueprint(repair.id);
      if (outcome.trialId) rememberTrial({ id: outcome.trialId, text: blueprint.text, supply: repair.supply });
      remember({ ...repair, finished });
      if (outcome.isBetter) onRepaired(outcome.changes, blueprint);
      await repairApi.stop(repair.id);
    },
  });
  const done = repair && !repair.finished && !isOther && status.data?.stage === 'DONE' ? status.data : undefined;
  useEffect(() => {
    if (done) take(done);
  }, [done, take]);
  return { repair, status, isOther, start, stop, error: start.error ?? stop.error ?? takeError };
}
