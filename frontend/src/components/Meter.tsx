import type { ReactNode } from 'react';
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

export interface Bar {
  id: string;
  icon: ReactNode;
  name: string;
  value: number;
  label: string;
  /** Details shown on hover. */
  detail: ReactNode;
}

/** Horizontal bars of one measure, longest first, each labelled with its value. */
export function BarList({ bars }: { bars: Bar[] }) {
  const longest = Math.max(...bars.map((bar) => bar.value), 0);
  return (
    <ul className={styles.bars}>
      {bars.map((bar) => (
        <li key={bar.id} className={styles.bar} tabIndex={0}>
          {bar.icon}
          <span className={styles.barName}>{bar.name}</span>
          <span className={styles.barTrack}>
            <span className={styles.barFill} style={{ width: `${longest > 0 ? (bar.value / longest) * 100 : 0}%` }} />
          </span>
          <span className={styles.barValue}>{bar.label}</span>
          <span className={styles.tooltip} role="tooltip">
            {bar.detail}
          </span>
        </li>
      ))}
    </ul>
  );
}
