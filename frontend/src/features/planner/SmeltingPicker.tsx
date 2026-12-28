import type { ReactNode } from 'react';
import type { Smelting } from '../../types/plan';
import styles from './planner.module.css';

/** Furnaces, then the belts they feed, then the blocks that use the plates. */
function Sketch({ children }: { children?: ReactNode }) {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      <path d="M2 38H16M46 38H78" stroke="var(--text-muted)" strokeWidth="2" fill="none" />
      {[32, 38, 44].map((y) => (
        <line key={y} x1="78" x2="190" y1={y} y2={y} stroke="var(--accent)" strokeWidth="3" />
      ))}
      <path d="M112 32V20M156 32V20M134 44V56" stroke="var(--text-muted)" strokeWidth="2" fill="none" />
      <g fill="var(--line-strong)">
        <rect x="16" y="22" width="30" height="14" rx="2" />
        <rect x="16" y="40" width="30" height="14" rx="2" />
        <rect x="98" y="8" width="28" height="12" rx="2" />
        <rect x="142" y="8" width="28" height="12" rx="2" />
        <rect x="120" y="56" width="28" height="12" rx="2" />
      </g>
      {children}
    </svg>
  );
}

const frame = { rx: 4, fill: 'none', stroke: 'var(--text-secondary)', strokeDasharray: '4 3' };

const CHOICES: { id: Smelting; name: string; text: string; sketch: ReactNode }[] = [
  {
    id: 'INCLUDED',
    name: 'Razem z fabryką',
    text: 'Doprowadzasz rudę. Piece stoją na początku, a ich płyty rozchodzą się na pakiety i resztę. Wszystko jest w jednym blueprincie.',
    sketch: (
      <Sketch>
        <rect x="8" y="2" width="188" height="72" {...frame} />
      </Sketch>
    ),
  },
  {
    id: 'SEPARATE',
    name: 'Osobno',
    text: 'Fabryka dostaje gotowe płyty. Pieców nie ma na schemacie, a ich osobny blueprint jest w „Przenieś do gry”. Ich rodzaj zmienisz w Ustawieniach, a moduły w zakładce Maszyny.',
    sketch: (
      <Sketch>
        <rect x="8" y="14" width="46" height="48" {...frame} />
        <rect x="70" y="2" width="126" height="72" {...frame} />
      </Sketch>
    ),
  },
];

interface SmeltingPickerProps {
  /** Nothing is marked until the user chooses. */
  smelting: Smelting | undefined;
  onChange: (smelting: Smelting) => void;
}

/** Whether the furnaces are designed into the factory or stand on their own. */
export function SmeltingPicker({ smelting, onChange }: SmeltingPickerProps) {
  return (
    <div className={styles.schemes} role="group" aria-label="Przepalanie rudy">
      {CHOICES.map(({ id, name, text, sketch }) => (
        <button key={id} type="button" className={styles.scheme} aria-pressed={id === smelting} onClick={() => onChange(id)}>
          {sketch}
          <b>{name}</b>
          <span>{text}</span>
        </button>
      ))}
    </div>
  );
}
