import type { LaboratorySide } from '../../types/plan';
import styles from '../research/research.module.css';

const SIDES: { side: LaboratorySide; name: string; factory: string; line: [x: number, y: number] }[] = [
  { side: 'LEFT', name: 'Z lewej', factory: 'M76 12h36v40h-36z', line: [8, 16] },
  { side: 'RIGHT', name: 'Z prawej', factory: 'M8 12h36v40h-36z', line: [52, 16] },
  { side: 'TOP', name: 'U góry', factory: 'M42 38h36v24h-36z', line: [30, 2] },
  { side: 'BOTTOM', name: 'U dołu', factory: 'M42 2h36v24h-36z', line: [30, 30] },
];
/** Sections in two rows, with chests along the way between them. */
const SECTIONS = 'M0 0h18v12h-18zM21 0h12v12h-12zM36 0h24v12h-24zM0 20h26v12h-26zM29 20h16v12h-16zM48 20h12v12h-12z';

interface PartsLineSidePickerProps {
  /** Nothing until the user decides. */
  side: LaboratorySide | undefined;
  onChange: (side: LaboratorySide) => void;
}

/** On which side of the exported factory the line of building parts stands. */
export function PartsLineSidePicker({ side: chosen, onChange }: PartsLineSidePickerProps) {
  return (
    <div className={styles.places} role="group" aria-label="Po której stronie fabryki ma stać linia części">
      {SIDES.map(({ side, name, factory, line: [x, y] }) => (
        <button key={side} type="button" className={styles.place} aria-pressed={side === chosen} onClick={() => onChange(side)}>
          <svg viewBox="0 0 120 64" aria-hidden>
            <path d={factory} fill="var(--line-strong)" />
            <path d={SECTIONS} transform={`translate(${x} ${y})`} fill="var(--accent)" />
          </svg>
          {name}
        </button>
      ))}
    </div>
  );
}
