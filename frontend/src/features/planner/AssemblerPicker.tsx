import { MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import { chooseAssembler, isAssembler } from '../../utils/buildingParts';
import { formatNumber } from '../../utils/format';
import belts from '../logistics/BeltPicker.module.css';
import styles from './planner.module.css';

interface AssemblerPickerProps {
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
}

/** Tier of the machines that craft. Nothing is marked until the user decides. */
export function AssemblerPicker({ plan, onChange }: AssemblerPickerProps) {
  const index = useGameIndex();
  const chosen = plan.machineChoices.crafting;
  const machine = chosen === undefined ? undefined : index.machines.get(chosen);
  return (
    <>
      <div className={belts.belts} role="group" aria-label="Maszyny montażowe">
        {index.dataset.machines.filter(({ id }) => isAssembler(id)).map(({ id, name, speed }) => (
          <button key={id} type="button" className={belts.belt} aria-pressed={id === chosen} onClick={() => onChange(chooseAssembler(plan, index, id))}>
            <MachineIcon id={id} size={28} />
            <span>
              <b>{name}</b>
              <span>szybkość {formatNumber(speed)}</span>
            </span>
          </button>
        ))}
      </div>
      <p className={styles.note}>
        {machine && !machine.categories.includes('crafting-with-fluid')
          ? `${machine.name} nie obsługuje cieczy. Jeśli któryś przedmiot jej potrzebuje, tylko on dostanie Assembling machine 2.`
          : 'Wybierz najlepszą, jaką masz już odblokowaną w grze.'}
      </p>
    </>
  );
}
