import type { ReactNode } from 'react';
import type { FactoryStyle } from '../../types/blueprint';
import type { BusDirection, BusSide } from '../../types/plan';
import { busDirectionOf, busSideOf } from '../../utils/bus';
import { cx } from '../../utils/classNames';
import styles from './planner.module.css';

/** Muted colours of what the belts in the sketches carry. */
const IRON = '#8d98a1';
const COPPER = '#bd6f4e';
const CIRCUITS = '#6d9a4c';
const PRODUCT = '#b8545a';

const MACHINE = 'var(--line-strong)';
const range = (count: number) => Array.from({ length: count }, (_, at) => at);

function Machines({ x, y, columns, rows, fill = MACHINE }: { x: number; y: number; columns: number; rows: number; fill?: string }) {
  return (
    <g fill={fill}>
      {range(columns * rows).map((at) => (
        <rect key={at} x={x + (at % columns) * 11} y={y + Math.floor(at / columns) * 11} width="10" height="10" rx="1.5" />
      ))}
    </g>
  );
}

/** Rows of machines with only the belts between them. */
function CompactSketch() {
  return (
    <svg viewBox="0 0 220 120" aria-hidden>
      <g strokeWidth="3.4" fill="none">
        <path d="M56 0V22.5H166" stroke={IRON} />
        <path d="M51 0V60.5H166" stroke={COPPER} />
        <path d="M60 98.5H170V120" stroke={PRODUCT} />
      </g>
      {[10, 25, 48, 63, 86, 101].map((y) => (
        <Machines key={y} x={60} y={y} columns={9} rows={1} />
      ))}
    </svg>
  );
}

const BUS_GROUPS = [
  { x: 14, color: IRON, belts: 4 },
  { x: 42, color: COPPER, belts: 4 },
  { x: 70, color: CIRCUITS, belts: 2 },
];
/** Branches to the production areas: from which belt and at what height. */
const BRANCHES = [
  { x: 28.5, y: 12, color: IRON },
  { x: 56.5, y: 24, color: COPPER },
  { x: 28.5, y: 52, color: IRON },
  { x: 74.5, y: 64, color: CIRCUITS },
  { x: 56.5, y: 92, color: COPPER },
  { x: 74.5, y: 104, color: CIRCUITS },
];
/** Moves the belts to the middle, with less room for areas on each side of them. */
const TO_MIDDLE = 64;

interface AreasProps {
  /** Where the belts begin, and where the areas do. */
  bus: number;
  left: number;
  columns: number;
}

/** Production areas right of the bus with the branches that lead to them. */
function Areas({ bus, left, columns }: AreasProps) {
  return (
    <>
      {BRANCHES.map(({ x, y, color }) => (
        <g key={y}>
          <path d={`M${bus + x} ${y}H${left}`} stroke="var(--canvas)" strokeWidth="6" />
          <path d={`M${bus + x} ${y}H${left}`} stroke={color} strokeWidth="3" />
          <rect x={bus + x - 5} y={y - 3} width="7" height="6" rx="1" fill="var(--text-secondary)" />
        </g>
      ))}
      {[6, 46, 86].map((y) => (
        <g key={y}>
          <rect x={left} y={y} width={columns * 11 + 8} height="26" rx="3" fill="none" stroke={MACHINE} strokeDasharray="4 3" />
          <Machines x={left + 5} y={y + 2.5} columns={columns} rows={2} />
        </g>
      ))}
    </>
  );
}

/** A quarter turn to the left, stretched to the same size. */
const TURNED = 'matrix(0 -0.545 1.833 0 0 120)';
const MIRRORED = 'matrix(-1 0 0 1 220 0)';

/** Groups of belts from top to bottom, with production areas beside them. */
function BusSketch({ side, direction }: { side: BusSide; direction: BusDirection }) {
  const isBoth = side === 'BOTH';
  const bus = isBoth ? TO_MIDDLE : 0;
  return (
    <svg viewBox="0 0 220 120" aria-hidden>
      <g transform={direction === 'HORIZONTAL' ? TURNED : undefined}>
        <g transform={side === 'LEFT' ? MIRRORED : undefined}>
          {BUS_GROUPS.map(({ x, color, belts }) => (
            <g key={x} stroke={color} strokeWidth="3.4">
              {range(belts).map((belt) => (
                <line key={belt} x1={bus + x + belt * 4.6} x2={bus + x + belt * 4.6} y1="0" y2="120" />
              ))}
            </g>
          ))}
          {isBoth ? (
            <>
              <Areas bus={bus} left={154} columns={5} />
              {[6, 46, 86].map((y) => (
                <g key={y}>
                  <path d={`M65 ${y + 13}H79`} stroke={IRON} strokeWidth="3" />
                  <rect x="2" y={y} width="63" height="26" rx="3" fill="none" stroke={MACHINE} strokeDasharray="4 3" />
                  <Machines x={7} y={y + 2.5} columns={5} rows={2} />
                </g>
              ))}
            </>
          ) : (
            <Areas bus={bus} left={112} columns={8} />
          )}
        </g>
      </g>
    </svg>
  );
}

const CHOICES: { id: FactoryStyle; name: string; text: string; sketch: (busSide: BusSide, direction: BusDirection) => ReactNode }[] = [
  {
    id: 'COMPACT',
    name: 'Zwarta fabryka',
    text: 'Zajmuje najmniej miejsca. Na schemacie każdy etap łączy się wprost z następnym, a w grze maszyny stoją jedna przy drugiej. Dobra na jeden produkt albo pakiet.',
    sketch: () => <CompactSketch />,
  },
  {
    id: 'MAIN_BUS',
    name: 'Main bus',
    text: 'Długie, równoległe taśmy w grupach z przerwami. Obok stoją bloki produkcji i biorą z nich to, czego potrzebują. Zajmuje więcej miejsca, ale łatwo dostawić kolejny blok. Maszyny pakietów naukowych stoją razem na końcu busa.',
    sketch: (busSide, direction) => <BusSketch side={busSide} direction={direction} />,
  },
];

interface StylePickerProps {
  /** Nothing is marked until the user chooses. */
  style: FactoryStyle | undefined;
  /** Where the sketch of the main bus shows the production areas. */
  busSide: BusSide | undefined;
  busDirection: BusDirection | undefined;
  onChange: (style: FactoryStyle) => void;
  /** Leaves out the descriptions. */
  brief?: boolean;
}

/** A tightly packed factory or a main bus with production areas beside it. */
export function StylePicker({ style, busSide, busDirection, onChange, brief = false }: StylePickerProps) {
  return (
    <div className={cx(styles.schemes, styles.styleChoices, brief && styles.briefSchemes)} role="group" aria-label="Jak ułożyć fabrykę">
      {CHOICES.map(({ id, name, text, sketch }) => (
        <button key={id} type="button" className={styles.scheme} aria-pressed={id === style} onClick={() => onChange(id)}>
          {sketch(busSideOf(busSide), busDirectionOf(busDirection))}
          <b>{name}</b>
          {!brief && <span>{text}</span>}
        </button>
      ))}
    </div>
  );
}
