import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Button } from '../../components/Button';
import { Select } from '../../components/fields';
import { calculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import { useOwnedPlan } from '../../hooks/useOwnedPlan';
import { useProjectStore } from '../../stores/projectStore';
import type { Step } from '../../types/calculation';
import type { BeaconSelection } from '../../types/plan';
import { formatNumber, formatPower } from '../../utils/format';
import { machineWorks, recipeWorks } from '../../utils/plan';
import { qualityRates } from './productionTools';
import styles from './calculation.module.css';

function QualityOutput({ step }: { step: Step }) {
  const index = useGameIndex();
  const tiers = index.dataset.qualities;
  const [base, setBase] = useState('normal');
  const items = step.outputs.filter(o => index.items.get(o.itemId)?.type === 'ITEM');
  if (!items.length || tiers.length < 2 || step.qualityChance <= 0) return null;
  return (
    <details className={styles.tool}>
      <summary>Jakość produktów na minutę</summary>
      <div className={styles.part}>
        <label>Wspólna jakość składników
          <Select label="Wspólna jakość składników" value={base} onChange={setBase}
            options={tiers.map(q => ({ value: q.id, label: q.name }))} />
        </label>
        {items.map(o => (
          <div key={o.itemId}>
            <b>{index.itemName(o.itemId)}</b>
            {qualityRates(tiers, base, step.qualityChance, o.perSecond * 60).map(({ quality, amount }) => (
              <div className={styles.amount} key={quality.id}>
                <span>{quality.name}</span><b>{amount > 0 && amount < 0.0001 ? '< 0,0001' : formatNumber(amount)}</b>
              </div>
            ))}
          </div>
        ))}
        <p className={styles.sub}>Prognoza zakłada odblokowane poziomy jakości. Bilans planu łączy wszystkie poziomy.</p>
      </div>
    </details>
  );
}

function BeaconOption({ step, beacons }: { step: Step; beacons: BeaconSelection[] }) {
  const plan = useOwnedPlan();
  const update = useProjectStore(s => s.updatePlan);
  const saved = useProjectStore(s => s.plan.recipeSetups);
  const recipeSetups = { ...plan.recipeSetups, [step.recipeId]: { ...plan.recipeSetups[step.recipeId], beacons } };
  const query = useQuery({ ...calculationOf({ ...plan, recipeSetups }), retry: false });
  const result = query.data;
  const work = result?.steps.find(s => s.recipeId === step.recipeId);
  return (
    <div className={styles.part}>
      <b>{beacons.length ? `W zasięgu · ${beacons[0]?.count}` : 'Bez beaconów'}</b>
      {query.isPending ? 'Obliczanie…' : !work || !result ? 'Wariant niedostępny' : <>
        <span>Maszyny {work.machinesBuilt} · beacony {work.beaconsBuilt}</span>
        <span>Cała fabryka średnio {formatPower(result.power.averageElectricWatts)}</span>
        <Button onClick={() => update({ recipeSetups: { ...saved, [step.recipeId]: { ...saved[step.recipeId], beacons } } })}>Ustaw ten wariant</Button>
      </>}
    </div>
  );
}

function BeaconComparison({ step }: { step: Step }) {
  const [show, setShow] = useState(false);
  const choices = step.setup?.beacons ?? [];
  const first = choices[0];
  if (!first) return null;
  return (
    <details className={styles.tool} onToggle={event => setShow(event.currentTarget.open)}>
      <summary>Porównaj beacony w planie</summary>
      {show && <div className={styles.part}>
        <BeaconOption step={step} beacons={[]} />
        {choices.length === 1 && [4, 8, 12].filter(n => n !== first.count).map(count => (
          <BeaconOption key={count} step={step} beacons={[{ ...first, count }]} />
        ))}
        <p className={styles.sub}>Obliczenia zakładają wybrany zasięg. Rozmieszczenie w blueprincie może go ograniczyć.</p>
      </div>}
    </details>
  );
}

export function StepTools({ step }: { step: Step }) {
  const index = useGameIndex();
  const plan = useOwnedPlan();
  const recipe = index.recipes.get(step.recipeId);
  const machine = index.machines.get(step.machineId ?? '');
  return <>
    <QualityOutput step={step} />
    <BeaconComparison step={step} />
    {recipe && index.dataset.planets.length > 1 && (
      <details className={styles.tool}>
        <summary>Gdzie można wykonać ten etap?</summary>
        <div className={styles.part}>
          {index.dataset.planets.map(planet => {
            const local = { ...plan, planetId: planet.id };
            const supplies = step.inputs.filter(o => planet.imports.includes(o.itemId));
            return <div key={planet.id}>
              <b>{planet.name}</b> · {!recipeWorks(local, index, recipe) ? 'receptura niedostępna'
                : machine && !machineWorks(local, index, machine) ? 'wymaga innej maszyny'
                : supplies.length ? 'typowy import – ' + supplies.map(o => index.itemName(o.itemId)).join(', ')
                : 'możliwa produkcja'}
            </div>;
          })}
        </div>
      </details>
    )}
  </>;
}
