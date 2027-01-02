import { useQuery } from '@tanstack/react-query';
import { Button } from '../../components/Button';
import { calculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import { useOwnedPlan } from '../../hooks/useOwnedPlan';
import { useProjectStore } from '../../stores/projectStore';
import type { Bottleneck } from '../../types/calculation';
import { improved, limits, upgrade } from './productionTools';
import styles from './calculation.module.css';

export function LogisticsFix({ issues }: { issues: Bottleneck[] }) {
  const index = useGameIndex();
  const plan = useOwnedPlan();
  const update = useProjectStore(s => s.updatePlan);
  const logistics = upgrade(plan, index, issues);
  const query = useQuery({
    ...calculationOf({ ...plan, logistics: logistics ?? plan.logistics }),
    enabled: !!logistics,
    retry: false,
  });
  const from = limits(issues);
  if (!from.arms && !from.extra) return null;
  const result = query.data;
  const to = result && limits(result.bottlenecks);
  return (
    <div className={styles.part} aria-live="polite">
      <h3 className={styles.partTitle}>Wąskie gardła transportu</h3>
      <p>Etapy z nadmiarem podajników {from.arms} · dodatkowe linie taśm {from.extra}</p>
      {!logistics ? <p>Brak szybszego wariantu w dostępnych ustawieniach.</p>
        : query.isError ? <p>Nie udało się sprawdzić zmiany logistyki.</p>
        : !result || !to ? <p>Sprawdzam szybszą logistykę…</p>
        : !improved(issues, result.bottlenecks) ? <p>Szybsza logistyka nie poprawia wyniku.</p>
        : <>
          <p>Po zmianie pozostanie {to.arms} etapów z nadmiarem podajników i {to.extra} dodatkowych linii taśm.</p>
          <p>{[
            logistics.beltId !== plan.logistics.beltId && index.belts.get(logistics.beltId ?? '')?.name,
            logistics.inserterId !== plan.logistics.inserterId && index.inserters.get(logistics.inserterId ?? '')?.name,
          ].filter(Boolean).join(' · ')}</p>
          <Button onClick={() => update({ logistics })}>Zastosuj w kalkulatorze i nowych fabrykach</Button>
        </>}
    </div>
  );
}
