import { useQuery } from '@tanstack/react-query';
import { calculationOf } from '../../hooks/useCalculation';
import { useDebounced } from '../../hooks/useDebounced';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { NumberField, Select } from '../../components/fields';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useOwnedPlan } from '../../hooks/useOwnedPlan';
import { useProjectStore } from '../../stores/projectStore';
import { formatNumber } from '../../utils/format';
import { chooseRecipe, machineWorks, powerRecipe, recipeWorks } from '../../utils/plan';
import { recycle, rocketTargets } from './productionTools';
import styles from './calculation.module.css';

function RecoveryTarget({ recipeId, item, amount }: { recipeId: string; item: string; amount: number }) {
  const index = useGameIndex();
  const plan = useOwnedPlan();
  const update = useProjectStore(s => s.updatePlan);
  const settled = useDebounced(amount, 300);
  const change = {
    ...chooseRecipe(plan, index, item, recipeId),
    targets: [...plan.targets, { itemId: item, amount: settled, unit: 'PER_MINUTE' as const }],
  };
  const query = useQuery({ ...calculationOf({ ...plan, ...change }), retry: false });
  if (query.isPending || settled !== amount) return <p>Sprawdzam odzysk w planie…</p>;
  const step = query.data?.steps.find(s => s.recipeId === recipeId);
  if (!step || step.machineId !== 'recycler') return <p>Nie można uzyskać tego celu z recyklingu w bieżącym planie.</p>;
  return <>
    <p>Po przeliczeniu całego planu · {step.machinesBuilt} recyklerów, wsad {formatNumber((step.inputs[0]?.perSecond ?? 0) * 60)}/min</p>
    <Button onClick={() => update(change)}>Dodaj cel i ustaw recykling jako źródło</Button>
  </>;
}

function Recycling() {
  const index = useGameIndex();
  const plan = useOwnedPlan();
  const [id, select] = useState('scrap-recycling');
  const [rate, setRate] = useState(60);
  const [product, setProduct] = useState('');
  const recycler = index.machines.get('recycler');
  if (!recycler || !machineWorks(plan, index, recycler)) return null;
  const recipes = index.dataset.recipes.filter(r => r.kind === 'RECYCLING' && r.ingredients.length === 1
    && (r.ingredients[0]?.amount ?? 0) > 0 && r.categories.some(c => recycler.categories.includes(c)) && recipeWorks(plan, index, r));
  const recipe = recipes.find(r => r.id === id) ?? recipes[0];
  if (!recipe) return null;
  const estimate = recycle(recipe, rate, recycler.speed);
  const choices = estimate.outputs.filter(o => o.item !== recipe.ingredients[0]?.item
    && !plan.targets.some(t => t.itemId === o.item) && !powerRecipe(plan, index, o.item));
  const selected = choices.find(o => o.item === product);
  return (
    <div className={styles.part}>
      <Select label="Materiał do recyklingu" value={recipe.id} onChange={value => { select(value); setProduct(''); }}
        options={recipes.map(r => ({ value: r.id, label: index.itemName(r.ingredients[0]?.item ?? r.id) }))} />
      <label>Wsad na minutę
        <NumberField label="Wsad na minutę" min={0.001} value={rate} onChange={setRate} />
      </label>
      <b>Recyklery bez premii · {estimate.machines}</b>
      <span>Średni odzysk na minutę</span>
      {estimate.outputs.map(({ item, amount }) => (
        <div className={styles.amount} key={item}><span>{index.itemName(item)}</span><b>{formatNumber(amount)}</b></div>
      ))}
      <p className={styles.sub}>Szacunek bez modułów i badań. Sortowanie wyjść wymaga osobnego układu.</p>
      {choices.length > 0 && <Select label="Produkt odzysku do dodania" value={selected?.item ?? ''} onChange={setProduct}
        options={[{ value: '', label: 'Wybierz nowy cel odzysku' }, ...choices.map(o => ({ value: o.item, label: index.itemName(o.item) }))]} />}
      {selected && <RecoveryTarget key={recipe.id + selected.item} recipeId={recipe.id} {...selected} />}
    </div>
  );
}

function Rockets() {
  const index = useGameIndex();
  const plan = useOwnedPlan();
  const update = useProjectStore(s => s.updatePlan);
  const [rate, setRate] = useState(1);
  const recipe = index.recipes.get('rocket-part');
  if (!recipe || !recipeWorks(plan, index, recipe)) return <p>Na tej powierzchni nie można budować rakiet.</p>;
  const existing = plan.targets.some(t => t.itemId === 'rocket-part');
  return (
    <div className={styles.part}>
      <label>Rakiety na minutę
        <NumberField label="Rakiety na minutę" min={0.001} max={10000} value={rate} onChange={setRate} />
      </label>
      <b>{formatNumber(rate * 50)} części rakiet na minutę</b>
      <p className={styles.sub}>Silosy i składniki zostaną przeliczone dla produkcji części. Czas startu i załadunku pominięto.</p>
      {plan.importedItems.includes('rocket-part') ? <p>Najpierw wyłącz import części rakiet.</p>
        : <Button onClick={() => update({ targets: rocketTargets(plan, rate) })}>
          {existing ? 'Zastąp cel części rakiet' : 'Dodaj części do celów'}
        </Button>}
    </div>
  );
}

export function SpaceTools() {
  const { dataset } = useGameIndex();
  const [open, setOpen] = useState(false);
  if (dataset.variant !== 'SPACE_AGE') return null;
  return (
    <Section title="Space Age">
      <details className={styles.tool}><summary>Silosy rakietowe</summary><Rockets /></details>
      <details className={styles.tool} onToggle={e => setOpen(e.currentTarget.open)}>
        <summary>Odzysk z recyklingu</summary>
        {open && <Recycling />}
      </details>
    </Section>
  );
}
