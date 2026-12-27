import { formatPercent } from '../utils/format';
import styles from './Meter.module.css';

/** Share of capacity in use. The exact value should stand next to it. */
export function Meter({ share, label }: { share: number; label: string }) {
  const width = Math.min(Math.max(share, 0), 1) * 100;
  return (
    <span className={styles.meter} role="img" aria-label={`${label}: ${formatPercent(share)}`}>
      <span className={styles.fill} style={{ width: `${width}%` }} />
    </span>
  );
}
