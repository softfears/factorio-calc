import { Panel } from '@xyflow/react';
import { useGameIndex } from '../../hooks/useGameData';
import type { FactoryLayout } from '../../types/layout';
import { isBus } from '../../utils/bus';
import styles from './planner.module.css';

interface PlannerLegendProps {
  layout: FactoryLayout;
  /** Some elements are not on the canvas. */
  isPartial: boolean;
  onExport: () => void;
}

/** What the colours of the lines mean. */
export function PlannerLegend({ layout, isPartial, onExport }: PlannerLegendProps) {
  const index = useGameIndex();
  return (
    <Panel position="top-left" className={styles.legend}>
      <span>przedmioty</span>
      <span className={styles.legendFluid}>ciecze</span>
      {layout.edges.some((edge) => index.isEnergy(edge.itemId)) && <span className={styles.legendEnergy}>prąd i ciepło</span>}
      <span className={styles.legendCritical}>za mała przepustowość</span>
      {layout.nodes.some(isBus) && <span className={styles.legendBus}>linia main busa: jeden przedmiot na równoległych taśmach</span>}
      {isPartial && <p>Płyty wchodzą tu gotowe. Pieców nie ma na schemacie, ich blueprint znajdziesz w „Przenieś do gry”.</p>}
      <p>
        To schemat połączeń. Prawdziwy układ taśm i maszyn pokaże{' '}
        <button type="button" onClick={onExport}>
          Przenieś do gry
        </button>
      </p>
    </Panel>
  );
}
