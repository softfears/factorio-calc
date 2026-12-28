import { Plus, Trash2 } from 'lucide-react';
import { useCallback, useState } from 'react';
import { Button, IconButton } from '../../components/Button';
import { NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { Item } from '../../types/gameData';
import type { ProductionTarget, RateUnit } from '../../types/plan';
import { ItemPicker } from '../items/ItemPicker';
import { AmountDialog } from './AmountDialog';
import styles from './calculation.module.css';
import { RATE_UNITS } from './rateUnits';

/** Asks for a product and its amount; the first target starts the whole calculation. */
export function AddTargetButton({ variant = 'secondary' }: { variant?: 'primary' | 'secondary' }) {
  const index = useGameIndex();
  const [picking, setPicking] = useState(false);
  const [pickedId, setPickedId] = useState<string>();
  const targets = useProjectStore((state) => state.plan.targets);
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const canBeTarget = useCallback(
    (item: Item) =>
      item.type !== 'ENERGY' && index.recipesProducing(item.id).length > 0 && !targets.some((target) => target.itemId === item.id),
    [index, targets],
  );
  return (
    <>
      <Button variant={variant} icon={Plus} onClick={() => setPicking(true)}>
        Dodaj produkt
      </Button>
      {picking && (
        <ItemPicker
          title="Co ma wytwarzać fabryka?"
          filter={canBeTarget}
          onPick={setPickedId}
          onClose={() => setPicking(false)}
        />
      )}
      {pickedId !== undefined && (
        <AmountDialog
          itemId={pickedId}
          unit={unit}
          onAdd={(target) => updatePlan({ targets: [...targets, target] })}
          onClose={() => setPickedId(undefined)}
        />
      )}
    </>
  );
}

export function TargetsEditor() {
  const index = useGameIndex();
  const targets = useProjectStore((state) => state.plan.targets);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const change = (itemId: string, part: Partial<ProductionTarget>) =>
    updatePlan({ targets: targets.map((target) => (target.itemId === itemId ? { ...target, ...part } : target)) });

  return (
    <>
      <ul className={styles.targets}>
        {targets.map((target) => {
          const name = index.itemName(target.itemId);
          return (
            <li key={target.itemId} className={styles.target}>
              <ItemIcon id={target.itemId} size={32} />
              <span className={styles.targetName}>{name}</span>
              <IconButton
                icon={Trash2}
                label={`Usuń ${name}`}
                onClick={() => updatePlan({ targets: targets.filter((other) => other !== target) })}
              />
              <div className={styles.targetRate}>
                <NumberField
                  label={`Wydajność: ${name}`}
                  value={target.amount}
                  min={0.0001}
                  onChange={(amount) => change(target.itemId, { amount })}
                />
                <Select
                  label={`Jednostka: ${name}`}
                  value={target.unit}
                  options={RATE_UNITS}
                  onChange={(unit) => change(target.itemId, { unit: unit as RateUnit })}
                />
              </div>
            </li>
          );
        })}
      </ul>
      <AddTargetButton />
    </>
  );
}
