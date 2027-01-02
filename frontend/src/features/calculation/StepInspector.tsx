import { StepBlock } from '../blueprints/production/ProductionBlocks';
import { StepTools } from './StepTools';
import { X } from 'lucide-react';
import { IconButton } from '../../components/Button';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useOwnedPlan } from '../../hooks/useOwnedPlan';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useProjectStore } from '../../stores/projectStore';
import type { Amount, Step } from '../../types/calculation';
import {
  formatInteger,
  formatNumber,
  formatPercent,
  formatPower,
  formatRate,
  formatSignedPercent,
} from '../../utils/format';
import { RECIPE_KIND_LABELS } from '../../utils/labels';
import { withEntry } from '../../utils/plan';
import { SetupEditor } from '../equipment/SetupEditor';
import { ItemSupply } from '../recipes/ItemSupply';
import { RecipeFormula } from '../recipes/RecipeFormula';
import styles from './calculation.module.css';

function Amounts({ title, amounts }: { title: string; amounts: Amount[] }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  if (amounts.length === 0) return null;
  return (
    <div className={styles.part}>
      <h3 className={styles.partTitle}>{title}</h3>
      {amounts.map((amount) => (
        <div key={amount.itemId} className={styles.amount}>
          <ItemIcon id={amount.itemId} size={20} />
          <span>{index.itemName(amount.itemId)}</span>
          <span>{formatRate(amount.perSecond, unitOf(amount.itemId))}</span>
        </div>
      ))}
    </div>
  );
}

function StepFacts({ step }: { step: Step }) {
  const facts: [string, string][] = [];
  if (step.machineId) {
    facts.push(
      ['Maszyny do postawienia', formatInteger(step.machinesBuilt)],
      ['Teoretycznie potrzeba', formatNumber(step.machinesRequired)],
      ['Obciążenie', formatPercent(step.utilization)],
      ['Szybkość maszyny', `${formatNumber(step.speed)}×`],
    );
    if (step.speedBonus !== 0) facts.push(['Zmiana szybkości', formatSignedPercent(step.speedBonus)]);
    if (step.productivity !== 0) facts.push(['Dodatkowa produkcja', formatSignedPercent(step.productivity)]);
    if (step.consumptionMultiplier !== 1) facts.push(['Zużycie energii', `${formatNumber(step.consumptionMultiplier)}×`]);
    if (step.qualityChance > 0) facts.push(['Szansa na lepszą jakość', formatPercent(step.qualityChance)]);
    facts.push(
      ['Średni pobór mocy', formatPower(step.power.averageElectricWatts)],
      ['Szczytowy pobór mocy', formatPower(step.power.peakElectricWatts)],
      ['Podajniki, szczyt', formatPower(step.power.peakInserterWatts)],
    );
    if (step.power.fuelWatts > 0) facts.push(['Energia z paliwa', formatPower(step.power.fuelWatts)]);
    if (step.power.heatWatts > 0) facts.push(['Ciepło', formatPower(step.power.heatWatts)]);
    if (step.beaconsBuilt > 0) facts.push(['Beacony', formatInteger(step.beaconsBuilt)]);
    if (step.inserters && step.inserters.total > 0) {
      const { inputPerMachine, outputPerMachine } = step.inserters;
      facts.push(['Podajniki na maszynę', `${inputPerMachine} wejście, ${outputPerMachine} wyjście`]);
    }
  } else {
    facts.push(['Przedmioty w trakcie', formatNumber(step.itemsInProcess)]);
  }
  return (
    <dl className={styles.facts}>
      {facts.map(([name, value]) => (
        <div key={name} style={{ display: 'contents' }}>
          <dt>{name}</dt>
          <dd>{value}</dd>
        </div>
      ))}
    </dl>
  );
}

/** Everything about one production stage, with its settings. */
export function StepInspector({ step, onClose }: { step: Step; onClose: () => void }) {
  const index = useGameIndex();
  const { recipeSetups, modules } = useOwnedPlan();
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const recipe = index.recipes.get(step.recipeId);
  const machine = step.machineId ? index.machines.get(step.machineId) : undefined;
  if (!recipe) return null;

  return (
    <div className={styles.inspector}>
      <header className={styles.head}>
        <RecipeIcon id={recipe.id} size={40} />
        <div>
          <h2 className={styles.headName}>{recipe.name}</h2>
          <div className={styles.sub}>{RECIPE_KIND_LABELS[recipe.kind]}</div>
        </div>
        <IconButton icon={X} label="Zamknij szczegóły" onClick={onClose} />
      </header>
      <RecipeFormula recipe={recipe} />
      <StepFacts step={step} />
      <StepTools key={recipe.id} step={step} />
      <StepBlock step={step} />
      <Amounts title="Zużywa" amounts={step.fuel ? [...step.inputs, step.fuel] : step.inputs} />
      <Amounts title="Wytwarza" amounts={step.outputs} />
      <div>
        <h3 className={styles.partTitle}>Skąd brać produkty tego etapu</h3>
        {step.outputs.map((output) => (
          <ItemSupply key={output.itemId} itemId={output.itemId} />
        ))}
      </div>
      {machine && (
        <SetupEditor
          key={`${recipe.id}/${machine.id}`}
          machine={machine}
          recipe={recipe}
          own={recipeSetups[recipe.id] ?? {}}
          effective={step.setup ?? {}}
          moduleLevel={modules?.tier}
          onChange={(setup) => updatePlan({ recipeSetups: withEntry(recipeSetups, recipe.id, setup) })}
        />
      )}
    </div>
  );
}
