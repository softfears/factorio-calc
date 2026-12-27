import { useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import styles from './dashboard.module.css';

interface LinkRowProps {
  href: string;
  icon: ReactNode;
  name: string;
  detail?: ReactNode;
  value: ReactNode;
}

/** A line of a summary that opens its details in another tab. */
export function LinkRow({ href, icon, name, detail, value }: LinkRowProps) {
  return (
    <li>
      <a className={styles.row} href={href}>
        {icon}
        <span className={styles.rowText}>
          {name}
          {detail && <span className={styles.detail}>{detail}</span>}
        </span>
        <span className={styles.value}>{value}</span>
      </a>
    </li>
  );
}

/** Shows the beginning of a long list and the rest on request. */
export function ShortList({ children, limit = 7 }: { children: ReactNode[]; limit?: number }) {
  const [all, setAll] = useState(false);
  const isLong = children.length > limit + 1;
  return (
    <>
      <ul>{isLong && !all ? children.slice(0, limit) : children}</ul>
      {isLong && (
        <Button variant="ghost" aria-expanded={all} onClick={() => setAll(!all)}>
          {all ? 'Pokaż mniej' : `Pokaż wszystkie (${children.length})`}
        </Button>
      )}
    </>
  );
}
