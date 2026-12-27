import { CircleAlert, CircleCheck, Info, TriangleAlert, type LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';
import { IconButton } from '../../components/Button';
import type { Bottleneck, Severity } from '../../types/calculation';
import { ApiError, type Violation } from '../../services/http';
import styles from './calculation.module.css';

const SEVERITY = {
  CRITICAL: { icon: CircleAlert, label: 'Krytyczne', style: styles.critical },
  WARNING: { icon: TriangleAlert, label: 'Ostrzeżenie', style: styles.warning },
  INFO: { icon: Info, label: 'Informacja', style: styles.info },
};

interface MessageProps {
  severity: Severity;
  text: string;
  label?: string;
  action?: ReactNode;
}

function Message({ severity, text, label, action }: MessageProps) {
  const { icon: Icon, label: severityLabel, style } = SEVERITY[severity];
  return (
    <li className={`${styles.message} ${style}`}>
      <Icon size={18} aria-hidden />
      <div>
        {(label ?? severity !== 'INFO') && <div className={styles.severity}>{label ?? severityLabel}</div>}
        {text}
      </div>
      {action}
    </li>
  );
}

interface BottleneckListProps {
  bottlenecks: Bottleneck[];
  limit?: number;
  action?: { icon: LucideIcon; label: string; run: (entry: Bottleneck) => void };
}

export function BottleneckList({ bottlenecks, limit, action }: BottleneckListProps) {
  const order: Severity[] = ['CRITICAL', 'WARNING', 'INFO'];
  const sorted = [...bottlenecks].sort(
    (a, b) => order.indexOf(a.severity) - order.indexOf(b.severity) || b.load - a.load,
  );
  const shown = sorted.slice(0, limit);
  if (sorted.length === 0) {
    return (
      <p className={styles.clear}>
        <CircleCheck size={18} aria-hidden />
        Nic nie ogranicza tej fabryki.
      </p>
    );
  }
  return (
    <ul className={styles.messages}>
      {shown.map((entry) => (
        <Message
          key={`${entry.type}-${entry.elementId}`}
          severity={entry.severity}
          text={entry.message}
          action={action && <IconButton icon={action.icon} label={action.label} onClick={() => action.run(entry)} />}
        />
      ))}
      {shown.length < sorted.length && (
        <li className={styles.clear}>oraz {sorted.length - shown.length} mniej ważnych</li>
      )}
    </ul>
  );
}

export function NoticeList({ notices }: { notices: { code: string; message: string }[] }) {
  if (notices.length === 0) return null;
  return (
    <ul className={styles.messages}>
      {notices.map((notice) => (
        <Message
          key={notice.message}
          severity={notice.code === 'CYCLE_UNSUSTAINABLE' ? 'WARNING' : 'INFO'}
          label={notice.code.startsWith('CYCLE') ? 'Zależność cykliczna' : undefined}
          text={notice.message}
        />
      ))}
    </ul>
  );
}

/** A failed calculation with the reasons given by the backend. */
export function ErrorBanner({ error }: { error: Error }) {
  const violations: Violation[] = error instanceof ApiError ? error.violations : [];
  return (
    <ul className={styles.messages} role="alert">
      <Message severity="CRITICAL" label="Błąd" text={error.message} />
      {violations.map((violation) => (
        <Message
          key={`${violation.path}-${violation.message}`}
          severity="WARNING"
          label={violation.path}
          text={violation.message}
        />
      ))}
    </ul>
  );
}
