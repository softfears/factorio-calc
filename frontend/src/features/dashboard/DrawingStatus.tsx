import { CircleCheck, TriangleAlert } from 'lucide-react';
import { ItemIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useLayoutAnalysis } from '../../hooks/useLayoutAnalysis';
import { routeHref } from '../../hooks/useRoute';
import { useProjectStore } from '../../stores/projectStore';
import type { CalculationResult } from '../../types/calculation';
import { formatRate } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import styles from './dashboard.module.css';
import { ShortList } from './LinkRow';

/** Differences below this share come from rounding, not from the factory. */
const REACHED = 0.9999;

/** Compares what the drawn factory delivers with the targets of the plan. */
export function DrawingStatus({ result }: { result: CalculationResult }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const hasDrawing = useProjectStore((state) => (state.layout?.nodes.length ?? 0) > 0);
  const { analysis, error } = useLayoutAnalysis();

  if (!hasDrawing) {
    return (
      <div className={styles.drawing}>
        <p className={styles.hint}>
          Nie masz jeszcze schematu. Planer narysuje fabrykę z tego planu i pokaże, czy wszystko się ze sobą łączy.
        </p>
        <a className={styles.link} href={routeHref('planner')}>
          Narysuj fabrykę
        </a>
      </div>
    );
  }
  if (error) return <ErrorBanner error={error} />;
  if (!analysis) return <p className={styles.hint}>Sprawdzam schemat…</p>;

  const products = result.items
    .filter((item) => item.demanded > 0)
    .map(({ itemId, demanded }) => {
      const delivered = analysis.targets
        .filter((target) => target.itemId === itemId)
        .reduce((sum, target) => sum + target.delivered, 0);
      return { itemId, demanded, delivered, share: delivered / demanded };
    })
    .sort((a, b) => a.share - b.share);
  const isEnough = products.every((product) => product.share >= REACHED);
  const problem = analysis.bottlenecks.find((entry) => entry.severity === 'CRITICAL');

  return (
    <div className={styles.drawing}>
      <p className={isEnough ? styles.fine : styles.short}>
        {isEnough ? <CircleCheck size={18} aria-hidden /> : <TriangleAlert size={18} aria-hidden />}
        {isEnough ? 'Schemat osiąga wszystkie cele.' : 'Schemat produkuje mniej, niż zakłada plan.'}
      </p>
      {!isEnough && problem && <p className={styles.hint}>{problem.message}</p>}
      <ShortList limit={5}>
        {products.map(({ itemId, demanded, delivered, share }) => (
          <li key={itemId} className={styles.progress}>
            <ItemIcon id={itemId} />
            <span>{index.itemName(itemId)}</span>
            <Meter share={share} label={index.itemName(itemId)} />
            <span className={styles.value}>
              {formatRate(delivered, unitOf(itemId))} <span className={styles.detail}>z {formatRate(demanded, unitOf(itemId))}</span>
            </span>
          </li>
        ))}
      </ShortList>
      <a className={styles.link} href={routeHref('planner')}>
        Otwórz schemat
      </a>
    </div>
  );
}
