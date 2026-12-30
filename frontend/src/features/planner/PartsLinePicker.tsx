import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { LaboratorySide, ProductionPlan } from '../../types/plan';
import type { PartGroup, PartRates, PartStock } from '../../utils/buildingParts';
import { PartPicker } from './PartPicker';
import { PartsLineSidePicker } from './PartsLineSidePicker';
import styles from './planner.module.css';

interface PartsLinePickerProps {
  /** Nothing until the user decides. */
  isOn: boolean | undefined;
  onToggle: (isOn: boolean) => void;
  groups: PartGroup[];
  parts: PartStock;
  onChange: (parts: PartStock) => void;
  rates: PartRates;
  onChangeRates: (rates: PartRates) => void;
  /** Of the line alone, one for every section. */
  plans: ProductionPlan[];
  /** Nothing until the user decides. */
  side: LaboratorySide | undefined;
  onChangeSide: (side: LaboratorySide) => void;
}

/** Shown on the picture: what players run out of first. */
const EXAMPLES = ['transport-belt', 'inserter', 'pipe', 'assembling-machine-1'];

/** A factory alone, or with a line beside it whose belt ends in chests. */
function Sketch({ hasLine }: { hasLine: boolean }) {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      {Array.from({ length: 9 }, (_, at) => (
        <rect key={at} x={(hasLine ? 14 : 71) + (at % 3) * 20} y={10 + Math.floor(at / 3) * 20} width="16" height="16" rx="2" fill="var(--line-strong)" />
      ))}
      {hasLine && (
        <>
          <path d="M84 8V68" stroke="var(--line-strong)" strokeDasharray="4 4" />
          {[18, 38, 58].map((y) => (
            <g key={y}>
              <rect x="96" y={y - 8} width="16" height="16" rx="2" fill="var(--accent)" />
              <path d={`M116 ${y}H158l-6 -4m6 4l-6 4`} stroke="var(--accent)" strokeWidth="3" fill="none" />
              <path d={`M164 ${y - 7}h20v14h-20zM164 ${y - 2}h20`} stroke="var(--text-secondary)" strokeWidth="2" fill="none" />
            </g>
          ))}
        </>
      )}
    </svg>
  );
}

/** Whether a separate line beside the factory makes parts for the player to take. */
export function PartsLinePicker({ isOn, onToggle, side, onChangeSide, ...picker }: PartsLinePickerProps) {
  const index = useGameIndex();
  return (
    <section className={styles.partsLine} aria-labelledby="scheme-parts-line">
      <header>
        <div>
          <h3 id="scheme-parts-line">Linia części obok fabryki</h3>
          <p>Taśmy, podajniki, rury i maszyny do dalszej budowy czekają w skrzyniach. Podchodzisz i bierzesz.</p>
        </div>
        <div className={styles.partsLineIcons} aria-hidden>
          {EXAMPLES.filter((id) => index.items.has(id)).map((id) => (
            <ItemIcon key={id} id={id} size={40} />
          ))}
        </div>
      </header>
      <div className={styles.schemes} role="group" aria-labelledby="scheme-parts-line">
        <button type="button" className={styles.scheme} aria-pressed={isOn === false} onClick={() => onToggle(false)}>
          <Sketch hasLine={false} />
          <b>Bez linii części</b>
          <span>Sama fabryka. Części do budowania robisz ręcznie albo gdzie indziej.</span>
        </button>
        <button type="button" className={styles.scheme} aria-pressed={isOn === true} onClick={() => onToggle(true)}>
          <Sketch hasLine />
          <b>Z linią części</b>
          <span>Obok staje osobny blok z własnymi piecami i wejściami rudy. Nie bierze płyt z main busa ani z pieców fabryki, a jego pełne skrzynie niczego nie zatrzymają.</span>
        </button>
      </div>
      {isOn && (
        <>
          <PartPicker {...picker} />
          <div className={styles.partsLineSide}>
            <h4>Po której stronie fabryki ma stać</h4>
            <PartsLineSidePicker side={side} onChange={onChangeSide} />
          </div>
        </>
      )}
    </section>
  );
}
