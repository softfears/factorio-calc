import { useGameIndex } from '../../hooks/useGameData';
import type { RobotNetwork } from '../../types/plan';
import { cx } from '../../utils/classNames';
import planner from '../planner/planner.module.css';

const BLOCKS = [18, 50, 118, 150].flatMap((x) => [12, 32, 52].map((y) => ({ x, y })));
const REPAIR_PORTS = [{ x: 68, y: 38 }, { x: 136, y: 38 }];
const TRANSPORT_PORTS = [30, 77, 123, 170].flatMap((x) => [19, 57].map((y) => ({ x, y })));
const PORTS: Record<RobotNetwork, { x: number; y: number }[]> = { NONE: [], REPAIR: REPAIR_PORTS, TRANSPORT: TRANSPORT_PORTS, WORKSHOP: TRANSPORT_PORTS };
const CHESTS = [48, 80, 148, 180].flatMap((x) => [15, 35, 55].map((y) => ({ x, y })));

/** Production blocks beside a main bus, with roboports and the areas in which their robots work. */
function Sketch({ network }: { network: RobotNetwork }) {
  const [halfWidth, halfHeight] = network === 'REPAIR' ? [66, 37] : [25, 20];
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      <g fill="var(--line-strong)">
        {BLOCKS.map(({ x, y }) => (
          <rect key={`${x} ${y}`} x={x} y={y} width="28" height="14" rx="2" />
        ))}
      </g>
      <path d="M92 2V74M97 2V74M102 2V74M107 2V74" stroke="#8d98a1" strokeWidth="3" />
      {PORTS[network].map(({ x, y }) => (
        <g key={`${x} ${y}`}>
          <rect
            x={x - halfWidth}
            y={y - halfHeight}
            width={2 * halfWidth}
            height={2 * halfHeight}
            fill={network === 'REPAIR' ? 'rgb(109 154 76 / 14%)' : 'rgb(224 138 46 / 14%)'}
            stroke={network === 'REPAIR' ? '#6d9a4c' : '#e08a2e'}
          />
          <rect x={x - 5} y={y - 5} width="10" height="10" rx="2" fill="#e08a2e" />
        </g>
      ))}
      {network === 'WORKSHOP' && CHESTS.map(({ x, y }) => <rect key={`${x} ${y}`} x={x} y={y} width="6" height="6" rx="1" fill="#c0503c" />)}
    </svg>
  );
}

const CHOICES: { value: RobotNetwork; name: string; text: string }[] = [
  { value: 'NONE', name: 'Bez robotów', text: 'Uszkodzenia naprawiasz i odbudowujesz sam.' },
  {
    value: 'REPAIR',
    name: 'Naprawa i budowa',
    text: 'Roboty same naprawiają, odbudowują zniszczone budynki i stawiają blueprinty na całej fabryce.',
  },
  {
    value: 'TRANSPORT',
    name: 'Naprawa, budowa i transport',
    text: 'Dodatkowo roboty noszą przedmioty między skrzyniami i do Ciebie, a do wieżyczek obrony amunicję. Potrzeba około dwa razy więcej roboportów.',
  },
  {
    value: 'WORKSHOP',
    name: 'Skrzynie i warsztat',
    text: 'Wszystko, co z transportem, a do tego skrzynie, z których roboty biorą produkty i półprodukty fabryki. Warsztat robi z tego części zapasowe i amunicję.',
  },
];

interface RobotPickerProps {
  /** Undefined until the user chooses. */
  network: RobotNetwork | undefined;
  /** Without the drawings. */
  brief?: boolean;
  onChange: (network: RobotNetwork) => void;
}

/** Which robots look after the factory. */
export function RobotPicker({ network, brief = false, onChange }: RobotPickerProps) {
  const roboport = useGameIndex().dataset.roboport;
  return (
    <>
      <div className={cx(planner.schemes, planner.robotChoices)} role="group" aria-label="Sieć logistyczna">
        {CHOICES.map(({ value, name, text }) => (
          <button key={value} type="button" className={planner.scheme} aria-pressed={value === network} onClick={() => onChange(value)}>
            {!brief && <Sketch network={value} />}
            <b>{name}</b>
            <span>{text}</span>
          </button>
        ))}
      </div>
      {!brief && roboport && network !== undefined && network !== 'NONE' && (
        <p className={planner.note}>
          Program sam rozstawi roboporty (stacje robotów) na wolnych polach, tak żeby ich zasięgi zachodziły na siebie i tworzyły jedną sieć. Roboport sięga na{' '}
          {2 * roboport.logisticDistance}×{2 * roboport.logisticDistance} pól z transportem i na {2 * roboport.constructionDistance}×
          {2 * roboport.constructionDistance} z budową. Ile robotów i części na zapas trzeba do nich włożyć, pokaże okno „Przenieś do gry”.
        </p>
      )}
    </>
  );
}
