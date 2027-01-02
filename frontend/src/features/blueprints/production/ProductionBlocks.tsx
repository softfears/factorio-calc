import { useState } from 'react';
import { Button } from '../../../components/Button';
import { Select } from '../../../components/fields';
import { useCalculation } from '../../../hooks/useCalculation';
import { useGameIndex } from '../../../hooks/useGameData';
import type { Step } from '../../../types/calculation';
import type { FactoryLayout } from '../../../types/layout';
import { downloadBlob, safeFileName } from '../../../utils/files';
import { productionBlock, productionText } from './productionBlock';
import styles from './production.module.css';

function Block({ data, count }: { data: NonNullable<ReturnType<typeof productionBlock>>; count: number }) {
  const index = useGameIndex();
  const [copied, mark] = useState<string>();
  const [error, fail] = useState(false);
  const key = JSON.stringify(data.blueprint);
  async function save(file: boolean) {
    fail(false);
    try {
      const text = await productionText(data);
      if (file) downloadBlob(new Blob([text], { type: 'text/plain' }), safeFileName(data.blueprint.label) + '.txt');
      else {
        await navigator.clipboard.writeText(text);
        mark(key);
      }
    } catch {
      fail(true);
    }
  }
  return <div className={styles.block}>
    <p>Jedna maszyna na blok. W planie {count} szt. {data.blueprint.description}</p>
    {data.wanted > 0 && <p>Beacony w bloku · {data.placed} z {data.wanted} w planie.
      {data.placed < data.wanted && ' Wydajność będzie inna niż w kalkulatorze.'}</p>}
    {data.outputs.length > 0 && <details>
      <summary>Kolejność wyjść ({data.outputs.length})</summary>
      <ol>{data.outputs.map(o => <li key={o.name + '/' + o.quality}>
        {index.itemName(o.name)} · {index.qualities.get(o.quality)?.name}
      </li>)}</ol>
    </details>}
    <div className={styles.actions}>
      <Button onClick={() => void save(false)}>{copied === key ? 'Skopiowano' : 'Kopiuj blok'}</Button>
      <Button onClick={() => void save(true)}>Pobierz plik</Button>
    </div>
    {error && <span role="alert">Nie udało się zapisać. Spróbuj pobrać plik.</span>}
  </div>;
}

export function StepBlock({ step }: { step: Step }) {
  const index = useGameIndex();
  const data = productionBlock(index, step);
  return data && <details className={styles.panel}>
    <summary>Osobny blueprint etapu</summary>
    <Block data={data} count={step.machinesBuilt} />
  </details>;
}

export function ProductionBlocks({ layout }: { layout: FactoryLayout }) {
  const index = useGameIndex();
  const { result, isUpdating, error } = useCalculation();
  const [selected, select] = useState('');
  if (!result || isUpdating || error) return null;
  const recipes = new Set(layout.nodes.map(n => n.recipeId));
  const options = result.steps.filter(s => recipes.has(s.recipeId) && productionBlock(index, s))
    .map(s => ({ value: s.recipeId, label: index.recipeName(s.recipeId) }));
  const id = options.find(o => o.value === selected)?.value ?? options[0]?.value;
  const step = result.steps.find(s => s.recipeId === id);
  const data = step && productionBlock(index, step);
  if (!data || !step) return null;
  return <details className={styles.panel}>
    <summary>Osobne bloki Space Age</summary>
    <p>Według ustawień kalkulatora. Wklej osobno i podłącz do fabryki.</p>
    <Select label="Etap do skopiowania" value={step.recipeId} options={options} onChange={select} />
    <Block data={data} count={step.machinesBuilt} />
  </details>;
}
