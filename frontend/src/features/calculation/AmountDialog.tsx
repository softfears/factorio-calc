import { useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionTarget, RateUnit } from '../../types/plan';
import styles from './calculation.module.css';
import { RATE_UNITS } from './rateUnits';

interface AmountDialogProps {
  itemId: string;
  unit: RateUnit;
  onAdd: (target: ProductionTarget) => void;
  onClose: () => void;
}

/** Asks how much of a chosen product to make. It suggests no amount, because that is for the user to decide. */
export function AmountDialog({ itemId, unit: usualUnit, onAdd, onClose }: AmountDialogProps) {
  const index = useGameIndex();
  const [amount, setAmount] = useState<number>();
  const [unit, setUnit] = useState(usualUnit);
  const add = () => {
    if (amount === undefined) return;
    onAdd({ itemId, amount, unit });
    onClose();
  };
  return (
    <Dialog
      title="Ile ma powstawać?"
      onClose={onClose}
      width={440}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Anuluj
          </Button>
          <Button variant="primary" disabled={amount === undefined} onClick={add}>
            Dodaj produkt
          </Button>
        </>
      }
    >
      <form
        className={styles.newTarget}
        onSubmit={(event) => {
          event.preventDefault();
          add();
        }}
      >
        <ItemIcon id={itemId} size={40} />
        <Field label={index.itemName(itemId)}>
          <div className={styles.targetRate}>
            <NumberField
              label={`Wydajność: ${index.itemName(itemId)}`}
              value={amount}
              min={0.0001}
              placeholder="Wpisz ilość"
              autoFocus
              onChange={setAmount}
              onClear={() => setAmount(undefined)}
            />
            <Select label="Jednostka" value={unit} options={RATE_UNITS} onChange={(next) => setUnit(next as RateUnit)} />
          </div>
        </Field>
      </form>
    </Dialog>
  );
}
