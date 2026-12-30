import { Locate } from 'lucide-react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { FactoryLayout, LayoutAnalysis } from '../../types/layout';
import { formatInteger, formatPower, formatRate } from '../../utils/format';
import calculation from '../calculation/calculation.module.css';
import { BottleneckList } from '../calculation/Messages';
import tools from './tools.module.css';

const countMachines = ({ nodes }: FactoryLayout) => nodes.reduce((sum, { machineCount = 0 }) => sum + machineCount, 0);

/** What the drawn factory achieves as a whole. */
export function LayoutSummary({ layout, shown, analysis, onLocate }: {
  layout: FactoryLayout;
  shown: FactoryLayout;
  analysis: LayoutAnalysis;
  onLocate: (elementId: string) => void;
}) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const hiddenMachines = countMachines(layout) - countMachines(shown);
  return (
    <div className={calculation.inspector}>
      <div className={calculation.part}>
        <h2 className={calculation.headName}>Narysowana fabryka</h2>
        <dl className={calculation.facts}>
          <dt>Maszyny</dt>
          <dd>{formatInteger(analysis.machines - hiddenMachines)}</dd>
          <dt>Średni pobór mocy</dt>
          <dd>{formatPower(analysis.averageElectricWatts)}</dd>
          <dt>Szczytowy pobór mocy</dt>
          <dd>{formatPower(analysis.peakElectricWatts)}</dd>
          <dt className={calculation.nested}>maszyny</dt>
          <dd>{formatPower(analysis.peakElectricWatts - analysis.inserterWatts)}</dd>
          <dt className={calculation.nested}>podajniki</dt>
          <dd>{formatPower(analysis.inserterWatts)}</dd>
          {analysis.generatedWatts > 0 && (
            <>
              <dt>Moc elektrowni</dt>
              <dd className={analysis.generatedWatts < analysis.peakElectricWatts ? tools.critical : undefined}>{formatPower(analysis.generatedWatts)}</dd>
            </>
          )}
          {analysis.accumulators > 0 && (
            <>
              <dt>Akumulatory na przerwy</dt>
              <dd>{formatInteger(analysis.accumulators)}</dd>
            </>
          )}
        </dl>
        {hiddenMachines > 0 && <p className={calculation.sub}>Moc obejmuje też osobne piece i ich koparki.</p>}
      </div>
      {analysis.targets.length > 0 && (
        <div className={calculation.part}>
          <h3 className={calculation.partTitle}>Osiągana produkcja</h3>
          {analysis.targets.map((target) => (
            <div key={target.nodeId} className={calculation.amount}>
              <ItemIcon id={target.itemId} size={20} />
              <span>{index.itemName(target.itemId)}</span>
              <span>
                {formatRate(target.delivered, unitOf(target.itemId))}
                <span className={calculation.sub}> z {formatRate(target.demanded, unitOf(target.itemId))}</span>
              </span>
            </div>
          ))}
        </div>
      )}
      <div className={calculation.part}>
        <h3 className={calculation.partTitle}>Wąskie gardła</h3>
        <BottleneckList
          bottlenecks={analysis.bottlenecks}
          limit={20}
          action={{ icon: Locate, label: 'Pokaż na schemacie', run: (entry) => onLocate(entry.elementId) }}
        />
      </div>
    </div>
  );
}
