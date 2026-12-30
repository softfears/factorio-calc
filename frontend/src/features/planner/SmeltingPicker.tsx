import type { ReactNode } from 'react';
import { Field, Segmented } from '../../components/fields';
import type { BusDirection, Smelting } from '../../types/plan';
import { CENTRE_SIDES, centreHint, centreSide, isCentre } from '../../utils/smeltingGroup';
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

/** Rows of furnaces beside the factory. Their belts lead over its edge and into it. */
function CentreSketch() {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      <g fill="var(--line-strong)">
        {[14, 34, 54].flatMap((y) => [y, y + 9].map((top) => <rect key={top} x="14" y={top} width="52" height="6" rx="1" />))}
        <rect x="104" y="26" width="24" height="12" rx="2" />
        <rect x="104" y="46" width="24" height="12" rx="2" />
        <rect x="166" y="26" width="24" height="12" rx="2" />
        <rect x="166" y="46" width="24" height="12" rx="2" />
      </g>
      <path d="M2 21.5H14M2 41.5H14M2 61.5H14" stroke="var(--text-muted)" strokeWidth="2" fill="none" />
      <path d="M66 21.5H76V4H154V72M66 41.5H80V8H148V72M66 61.5H84V12H142V72" stroke="var(--accent)" strokeWidth="2.5" fill="none" />
      <path d="M142 32H128M142 52H128M154 32H166M154 52H166" stroke="var(--text-muted)" strokeWidth="2" fill="none" />
    </svg>
  );
}

const CHOICES: { id: Smelting; name: string; text: string; start: string; sketch: ReactNode }[] = [
  {
    id: 'INCLUDED',
    name: 'Razem z fabryką',
    text: 'Doprowadzasz rudę. Piece stoją na początku, a ich płyty rozchodzą się na pakiety i resztę. Wszystko jest w jednym blueprincie.',
    start: 'Piece zaczynają od pustych taśm, więc płyty dojdą do dalszych maszyn dopiero po chwili. Podłącz całą rudę od razu.',
    sketch: (
      <Sketch>
        <rect x="8" y="2" width="188" height="72" {...frame} />
      </Sketch>
    ),
  },
  {
    id: 'CENTRE_WEST',
    name: 'Centrum obok fabryki',
    text: 'Doprowadzasz rudę. Wszystkie piece stoją razem po wybranej stronie fabryki: z lewej, z prawej, nad nią albo pod nią. Gotowe płyty wchodzą do niej taśmami. Centrum skopiujesz razem z fabryką albo jako osobny blueprint.',
    start: 'Najpierw zapełniają się taśmy między centrum a fabryką, a dopiero potem płyty docierają do maszyn. Podłącz całą rudę od razu.',
    sketch: <CentreSketch />,
  },
  {
    id: 'SEPARATE',
    name: 'Osobno',
    text: 'Fabryka dostaje gotowe płyty. Pieców nie ma na schemacie, a ich osobny blueprint jest w „Przenieś do gry”. Ich rodzaj zmienisz w Ustawieniach, a moduły w zakładce Maszyny.',
    start: 'Uruchom piece wcześniej niż fabrykę. Gdy taśmy z płytami będą pełne, fabryka od początku dostanie tyle, ile potrzebuje.',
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
  /** Of the main bus; `undefined` for a compact factory. */
  direction?: BusDirection;
  /** Furnaces of a city stand in blocks of their own anyway, so there is no centre beside it. */
  isCity?: boolean;
  onChange: (smelting: Smelting) => void;
}

/** Whether the furnaces are designed into the factory or stand on their own. */
export function SmeltingPicker({ smelting: chosen, direction, isCity = false, onChange }: SmeltingPickerProps) {
  const smelting = isCity && isCentre(chosen) ? 'INCLUDED' : chosen;
  const centre = centreSide(smelting, direction);
  const start = CHOICES.find(({ id }) => id === smelting || (centre !== undefined && isCentre(id)))?.start;
  return (
    <>
    <div className={styles.schemes} role="group" aria-label="Przepalanie rudy">
      {CHOICES.filter(({ id }) => !isCity || !isCentre(id)).map(({ id, name, text, sketch }) => (
        <button key={id} type="button" className={styles.scheme} aria-pressed={id === smelting || (centre !== undefined && isCentre(id))} onClick={() => onChange(isCentre(id) && centre ? centre : id)}>
          {sketch}
          <b>{name}</b>
          <span>{text}</span>
        </button>
      ))}
    </div>
    {centre && (
      <div className={styles.busSide}>
        <Field label="Gdzie ma stać centrum przepalania">
          <Segmented label="Gdzie ma stać centrum przepalania" value={centre} options={CENTRE_SIDES} onChange={onChange} />
        </Field>
        <p className={styles.note}>{centreHint(centre, direction)}</p>
      </div>
    )}
    {start && (
      <p className={styles.startNote}>
        <b>Rozruch:</b> {start}
      </p>
    )}
    </>
  );
}
