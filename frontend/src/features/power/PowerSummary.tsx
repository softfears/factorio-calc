import { Plug } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { CalculationResult } from '../../types/calculation';
import { formatInteger, formatPower, plural } from '../../utils/format';
import { hasGoals } from '../../utils/plan';
import { PowerEditor, SourceIcon } from './PowerEditor';
import styles from './power.module.css';

/** What the power plant gives compared with what the factory draws. */
export function plantDetail(result: CalculationResult): string {
  const { powerPlant: plant, power } = result;
  if (!plant) return `Fabryka pobiera do ${formatPower(power.peakElectricWatts)}`;
  const { accumulators } = plant;
  const stored = accumulators > 0 ? `, ${formatInteger(accumulators)} ${plural(accumulators, 'akumulator', 'akumulatory', 'akumulatorów')}` : '';
  const machines = formatPower(power.peakElectricWatts - power.inserterWatts);
  const reserve = plant.demandWatts - power.peakElectricWatts;
  const spare = reserve > 1000 ? `, zapas ${formatPower(reserve)}` : '';
  return `Daje ${formatPower(plant.capacityWatts)}, potrzeba ${formatPower(plant.demandWatts)}: maszyny ${machines}, podajniki ${formatPower(power.inserterWatts)}${spare}${stored}`;
}

/** The power source of the open factory, with a button that changes it. */
export function PowerSummary({ result }: { result?: CalculationResult }) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const [isEditing, setIsEditing] = useState(false);
  const source = plan.power && index.powerSources.get(plan.power.sourceId);
  const isUndecided = !source && !hasGoals(plan);
  return (
    <div className={styles.summary}>
      {source ? <SourceIcon source={source} /> : <Plug size={32} aria-hidden />}
      <div>
        <div>{source?.name ?? (isUndecided ? 'Jeszcze nie wybrano' : 'Prąd z zewnątrz')}</div>
        {result && <div className={styles.detail}>{plantDetail(result)}</div>}
      </div>
      <Button onClick={() => setIsEditing(true)}>{isUndecided ? 'Wybierz' : 'Zmień'}</Button>
      {isEditing && (
        <Dialog
          title="Zasilanie fabryki"
          width={720}
          onClose={() => setIsEditing(false)}
          footer={
            <Button variant="primary" onClick={() => setIsEditing(false)}>
              Gotowe
            </Button>
          }
        >
          <PowerEditor plan={plan} power={plan.power} onChange={(power) => updatePlan({ power })} />
        </Dialog>
      )}
    </div>
  );
}
