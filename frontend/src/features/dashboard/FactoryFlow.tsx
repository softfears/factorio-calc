import { ArrowRight } from 'lucide-react';
import type { ReactNode } from 'react';
import { Button } from '../../components/Button';
import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { routeHref } from '../../hooks/useRoute';
import { useProjectStore } from '../../stores/projectStore';
import type { CalculationResult, ItemBalance } from '../../types/calculation';
import { formatInteger, formatPower, formatRate, plural } from '../../utils/format';
import { TargetsEditor } from '../calculation/TargetsEditor';
import styles from './dashboard.module.css';
import { LinkRow, ShortList } from './LinkRow';

function Stage({ title, hint, children }: { title: string; hint: string; children: ReactNode }) {
  return (
    <section className={styles.stage}>
      <h2 className={styles.stageTitle}>{title}</h2>
      <p className={styles.hint}>{hint}</p>
      {children}
    </section>
  );
}

export function linesLabel({ transport }: ItemBalance): string {
  const { built, kind } = transport;
  if (kind === 'WIRE') return 'sieć elektryczna';
  return kind === 'BELT'
    ? `${formatInteger(built)} ${plural(built, 'taśma', 'taśmy', 'taśm')}`
    : `${formatInteger(built)} ${plural(built, 'rurociąg', 'rurociągi', 'rurociągów')}`;
}

function Supplies({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const supplies = result.items
    .filter((item) => item.raw || item.imported > 0)
    .map((item) => ({ item, rate: item.raw ? item.produced + item.imported : item.imported }))
    .sort((a, b) => Number(index.isFluid(a.item.itemId)) - Number(index.isFluid(b.item.itemId)) || b.rate - a.rate);

  const originOf = (itemId: string) => {
    const source = result.steps.find(
      (step) => step.machineId && step.outputs.some((output) => output.itemId === itemId),
    );
    return source?.machineId
      ? `${formatInteger(source.machinesBuilt)} × ${index.machineName(source.machineId)}`
      : 'z zewnątrz';
  };

  return (
    <Stage title="1. Dostarcz surowce" hint="Tyle fabryka zużywa, gdy pracuje w pełnym tempie.">
      <ShortList>
        {supplies.map(({ item, rate }) => (
          <LinkRow
            key={item.itemId}
            href={routeHref('resources', item.itemId)}
            icon={<ItemIcon id={item.itemId} size={28} />}
            name={index.itemName(item.itemId)}
            detail={`${originOf(item.itemId)}, ${linesLabel(item)}`}
            value={formatRate(rate, unitOf(item.itemId))}
          />
        ))}
      </ShortList>
    </Stage>
  );
}

function Machines({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const machines = [...result.machines].sort((a, b) => b.built - a.built);
  const powerOf = ({ machineId, peakElectricWatts, fuelWatts }: (typeof machines)[number]) => {
    if (index.machines.get(machineId)?.kind === 'GENERATOR') return 'wytwarza prąd';
    if (peakElectricWatts > 0) return `${formatPower(peakElectricWatts)} prądu`;
    return fuelWatts > 0 ? `${formatPower(fuelWatts)} z paliwa` : 'bez zasilania';
  };
  return (
    <Stage title="2. Postaw maszyny" hint="Liczby są zaokrąglone w górę, razem z wydobyciem surowców.">
      <ShortList>
        {machines.map((machine) => (
          <LinkRow
            key={machine.machineId}
            href={routeHref('machines', machine.machineId)}
            icon={<MachineIcon id={machine.machineId} size={28} />}
            name={index.machineName(machine.machineId)}
            detail={powerOf(machine)}
            value={formatInteger(machine.built)}
          />
        ))}
      </ShortList>
    </Stage>
  );
}

function Products() {
  const targets = useProjectStore((state) => state.plan.targets);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const scale = (factor: number) =>
    updatePlan({ targets: targets.map((target) => ({ ...target, amount: target.amount * factor })) });
  return (
    <Stage title="3. Odbieraj produkty" hint="Zmień ilość, a reszta przeliczy się sama.">
      <TargetsEditor />
      <div className={styles.scale}>
        <span className={styles.hint}>Cała fabryka:</span>
        <Button aria-label="Zmniejsz fabrykę o połowę" onClick={() => scale(0.5)}>× 0,5</Button>
        <Button aria-label="Podwój fabrykę" onClick={() => scale(2)}>× 2</Button>
      </div>
    </Stage>
  );
}

interface FactoryFlowProps {
  result: CalculationResult;
  /** Shown under the supplies and machines. */
  issues: ReactNode;
  /** Shown under the products. */
  drawing: ReactNode;
}

/** The factory read from left to right: what goes in, what stands inside, what comes out. */
export function FactoryFlow({ result, issues, drawing }: FactoryFlowProps) {
  return (
    <div className={styles.flow}>
      <div className={styles.inside}>
        <Supplies result={result} />
        <ArrowRight className={styles.arrow} size={22} aria-hidden />
        <Machines result={result} />
        <div className={styles.issuesPart}>{issues}</div>
      </div>
      <ArrowRight className={styles.arrow} size={22} aria-hidden />
      <div className={styles.outside}>
        <Products />
        <div className={styles.drawingPart}>{drawing}</div>
      </div>
    </div>
  );
}
