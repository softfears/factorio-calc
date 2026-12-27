import { ItemIcon, MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import table from '../../components/table.module.css';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { CalculationResult, Step } from '../../types/calculation';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber, formatPercent, formatPower, formatRate } from '../../utils/format';

interface StepTableProps {
  result: CalculationResult;
  selectedId?: string;
  onSelect: (recipeId: string) => void;
}

function StepRow({ step, result, selected, onSelect }: { step: Step; result: CalculationResult; selected: boolean; onSelect: () => void }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const mainOutput = step.outputs[0];
  const transport = mainOutput && result.items.find((item) => item.itemId === mainOutput.itemId)?.transport;
  return (
    <tr className={cx(table.clickable, selected && table.selected)} onClick={onSelect}>
      <td>
        <button type="button" className={table.name} aria-pressed={selected}>
          <RecipeIcon id={step.recipeId} size={28} />
          {index.recipeName(step.recipeId)}
        </button>
      </td>
      <td className={table.number}>{mainOutput ? formatRate(mainOutput.perSecond, unitOf(mainOutput.itemId)) : ''}</td>
      <td>
        {step.machineId ? (
          <span className={table.name}>
            <MachineIcon id={step.machineId} />
            <span className={table.strong}>{formatInteger(step.machinesBuilt)}</span>
          </span>
        ) : (
          <span className={table.muted}>bez maszyny</span>
        )}
      </td>
      <td className={table.number}>{step.machineId ? formatNumber(step.machinesRequired) : ''}</td>
      <td className={table.optional} style={{ width: 90 }}>{step.machineId && <Meter share={step.utilization} label="Obciążenie" />}</td>
      <td className={table.number}>{step.machineId ? formatPercent(step.utilization) : ''}</td>
      <td className={table.number}>{step.machineId && <StepPower step={step} />}</td>
      <td className={table.optional}>
        {transport && transport.kind !== 'WIRE' && (
          <span className={table.name}>
            {transport.beltId ? (
              <BeltAmount beltId={transport.beltId} built={transport.built} required={transport.required} />
            ) : (
              <>
                <ItemIcon id={mainOutput.itemId} size={20} /> {formatInteger(transport.built)}{' '}
                <span className={table.sub}>rurociąg</span>
              </>
            )}
          </span>
        )}
      </td>
    </tr>
  );
}

/** Burner machines draw no electricity, so their energy is shown as fuel. */
function StepPower({ step }: { step: Step }) {
  const { averageElectricWatts, fuelWatts } = step.power;
  if (averageElectricWatts > 0 || fuelWatts === 0) return formatPower(averageElectricWatts);
  return (
    <>
      <span className={table.sub}>paliwo</span> {formatPower(fuelWatts)}
    </>
  );
}

function BeltAmount({ beltId, built, required }: { beltId: string; built: number; required: number }) {
  const index = useGameIndex();
  return (
    <>
      <ItemIcon id={beltId} size={20} /> {formatInteger(built)}
      <span className={table.sub} title={index.belts.get(beltId)?.name}>
        ({formatNumber(required)})
      </span>
    </>
  );
}

export function StepTable({ result, selectedId, onSelect }: StepTableProps) {
  return (
    <div className={table.scroll}>
      <table className={table.table}>
        <thead>
          <tr>
            <th>Etap</th>
            <th className={table.number}>Wydajność</th>
            <th>Maszyny</th>
            <th className={table.number}>Teoretycznie</th>
            <th className={table.optional} />
            <th className={table.number}>Obciążenie</th>
            <th className={table.number}>Średnia moc</th>
            <th className={table.optional}>Transport</th>
          </tr>
        </thead>
        <tbody>
          {result.steps.map((step) => (
            <StepRow
              key={step.recipeId}
              step={step}
              result={result}
              selected={step.recipeId === selectedId}
              onSelect={() => onSelect(step.recipeId)}
            />
          ))}
        </tbody>
      </table>
    </div>
  );
}
