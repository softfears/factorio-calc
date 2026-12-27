import { ArrowRight } from 'lucide-react';
import { Button } from '../components/Button';
import { ItemIcon, MachineIcon } from '../components/GameIcon';
import { BarList } from '../components/Meter';
import { EmptyState, Section } from '../components/Section';
import table from '../components/table.module.css';
import { BottleneckList, ErrorBanner, NoticeList } from '../features/calculation/Messages';
import { AddTargetButton } from '../features/calculation/TargetsEditor';
import { useCalculation } from '../hooks/useCalculation';
import { useGameIndex } from '../hooks/useGameData';
import { routeHref, type Route } from '../hooks/useRoute';
import { useProjectStore } from '../stores/projectStore';
import type { CalculationResult } from '../types/calculation';
import { cx } from '../utils/classNames';
import { formatInteger, formatNumber, formatPower, formatRate } from '../utils/format';
import page from './page.module.css';

const goTo = (route: Route) => () => {
  window.location.hash = routeHref(route);
};

function Readout({ result }: { result: CalculationResult }) {
  const { power } = result;
  const machines = result.machines.reduce((sum, machine) => sum + machine.built, 0);
  const required = result.machines.reduce((sum, machine) => sum + machine.required, 0);
  const beacons = result.steps.reduce((sum, step) => sum + step.beaconsBuilt, 0);
  return (
    <dl className={page.readout}>
      <div>
        <dt>Maszyny</dt>
        <dd>
          {formatInteger(machines)} <small>teoretycznie {formatNumber(required)}</small>
        </dd>
      </div>
      <div>
        <dt>Energia elektryczna</dt>
        <dd>
          {formatPower(power.averageElectricWatts)} <small>szczyt {formatPower(power.peakElectricWatts)}</small>
        </dd>
      </div>
      {power.fuelWatts > 0 && (
        <div>
          <dt>Energia z paliwa</dt>
          <dd>{formatPower(power.fuelWatts)}</dd>
        </div>
      )}
      {power.heatWatts > 0 && (
        <div>
          <dt>Ciepło</dt>
          <dd>{formatPower(power.heatWatts)}</dd>
        </div>
      )}
      {beacons > 0 && (
        <div>
          <dt>Beacony</dt>
          <dd>{formatInteger(beacons)}</dd>
        </div>
      )}
      <div>
        <dt>Etapy produkcji</dt>
        <dd>{formatInteger(result.steps.length)}</dd>
      </div>
    </dl>
  );
}

function TargetsTable({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  return (
    <table className={table.table}>
      <thead>
        <tr>
          <th>Produkt</th>
          <th className={table.number}>Cel</th>
          <th className={table.number}>Wytwarzane łącznie</th>
          <th>Transport</th>
        </tr>
      </thead>
      <tbody>
        {result.items
          .filter((item) => item.demanded > 0)
          .map((item) => (
            <tr key={item.itemId}>
              <td>
                <span className={table.name}>
                  <ItemIcon id={item.itemId} size={28} /> {index.itemName(item.itemId)}
                </span>
              </td>
              <td className={cx(table.number, table.strong)}>{formatRate(item.demanded, unit)}</td>
              <td className={table.number}>{formatRate(item.produced, unit)}</td>
              <td>
                {formatInteger(item.transport.built)}{' '}
                <span className={table.sub}>
                  × {item.transport.beltId ? index.belts.get(item.transport.beltId)?.name : 'rurociąg'}
                </span>
              </td>
            </tr>
          ))}
      </tbody>
    </table>
  );
}

function RawNeeds({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const needs = result.items
    .filter((item) => item.raw || item.imported > 0)
    .map((item) => ({ ...item, need: item.raw ? item.produced + item.imported : item.imported }))
    .sort((a, b) => b.need - a.need);
  /** Units of items and fluids are not comparable, so each kind has its own scale. */
  const groups = [
    { title: 'Przedmioty', items: needs.filter((item) => !index.isFluid(item.itemId)) },
    { title: 'Ciecze', items: needs.filter((item) => index.isFluid(item.itemId)) },
  ].filter((group) => group.items.length > 0);
  return groups.map(({ title, items }) => (
    <div key={title}>
      {groups.length > 1 && <h3 className={page.group}>{title}</h3>}
      <BarList
        bars={items.map((item) => ({
          id: item.itemId,
          icon: <ItemIcon id={item.itemId} />,
          name: index.itemName(item.itemId),
          value: item.need,
          label: formatRate(item.need, unit),
          detail: (
            <>
              {index.itemName(item.itemId)}: {formatNumber(item.transport.required)} z{' '}
              {formatInteger(item.transport.built)} ×{' '}
              {item.transport.beltId ? index.belts.get(item.transport.beltId)?.name : 'rurociąg'}
            </>
          ),
        }))}
      />
    </div>
  ));
}

function PowerByMachine({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const machines = result.machines
    .filter((machine) => machine.averageElectricWatts > 0)
    .sort((a, b) => b.averageElectricWatts - a.averageElectricWatts);
  if (machines.length === 0) return <p className={page.lead}>Żadna maszyna nie korzysta z prądu.</p>;
  return (
    <BarList
      bars={machines.map((machine) => ({
        id: machine.machineId,
        icon: <MachineIcon id={machine.machineId} />,
        name: index.machineName(machine.machineId),
        value: machine.averageElectricWatts,
        label: formatPower(machine.averageElectricWatts),
        detail: `${formatInteger(machine.built)} × ${index.machineName(machine.machineId)}, szczyt ${formatPower(machine.peakElectricWatts)}`,
      }))}
    />
  );
}

export function DashboardPage() {
  const { result, error, isUpdating, hasTargets } = useCalculation();
  const description = useProjectStore((state) => state.description);

  return (
    <div className={page.page}>
      {description && <p className={page.lead}>{description}</p>}
      {!hasTargets && (
        <EmptyState title="Ta fabryka nic jeszcze nie produkuje" action={<AddTargetButton variant="primary" />}>
          Wybierz pierwszy produkt, a zobaczysz tu zapotrzebowanie na surowce, liczbę maszyn, energię i wąskie gardła.
        </EmptyState>
      )}
      {error && <ErrorBanner error={error} />}
      {result && (
        <div className={cx(page.stack, isUpdating && page.updating)}>
          <Readout result={result} />
          <div className={page.columns}>
            <div>
              <Section
                title="Produkcja"
                actions={
                  <Button variant="ghost" icon={ArrowRight} onClick={goTo('calculator')}>
                    Kalkulator
                  </Button>
                }
              >
                <div className={table.scroll}>
                  <TargetsTable result={result} />
                </div>
              </Section>
              <Section
                title="Zapotrzebowanie na surowce"
                actions={
                  <Button variant="ghost" icon={ArrowRight} onClick={goTo('resources')}>
                    Wszystkie zasoby
                  </Button>
                }
              >
                <RawNeeds result={result} />
              </Section>
            </div>
            <div>
              <Section title="Wąskie gardła">
                <BottleneckList bottlenecks={result.bottlenecks} limit={6} />
              </Section>
              <Section
                title="Średni pobór prądu według maszyn"
                actions={
                  <Button variant="ghost" icon={ArrowRight} onClick={goTo('machines')}>
                    Maszyny
                  </Button>
                }
              >
                <PowerByMachine result={result} />
              </Section>
            </div>
          </div>
          <NoticeList notices={result.notices} />
        </div>
      )}
    </div>
  );
}
