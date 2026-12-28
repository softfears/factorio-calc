import type { LaboratoryPlace, LaboratorySide } from '../../types/plan';
import styles from './research.module.css';

const SIDES: { side: LaboratorySide; name: string; labs: [x: number, y: number]; belts: string }[] = [
  { side: 'LEFT', name: 'Z lewej', labs: [6, 20], belts: 'M58 48V54H24V46' },
  { side: 'RIGHT', name: 'Z prawej', labs: [78, 20], belts: 'M62 48V54H96V46' },
  { side: 'TOP', name: 'U góry', labs: [42, 1], belts: 'M60 48V54H84V9H80' },
  { side: 'BOTTOM', name: 'U dołu', labs: [42, 45], belts: 'M60 38V45' },
];
/** Factory in the sketch, moved away from the laboratories. */
const FACTORY: Record<LaboratorySide, string> = { LEFT: 'M46 14h40v34h-40z', RIGHT: 'M34 14h40v34h-40z', TOP: 'M34 22h40v26h-40z', BOTTOM: 'M38 6h44v32h-44z' };

interface LabPlacePickerProps {
  place: LaboratoryPlace | undefined;
  onChange: (place: LaboratoryPlace) => void;
}

const isMoved = (place: LaboratoryPlace | undefined) => place?.x !== undefined && place.y !== undefined;

/** On which side of the exported factory the laboratories stand. No side is marked once the user has moved them by hand. */
export function LabPlacePicker({ place, onChange }: LabPlacePickerProps) {
  const chosen = isMoved(place) ? undefined : (place?.side ?? 'BOTTOM');
  return (
    <div className={styles.places} role="group" aria-label="Gdzie mają stać laboratoria">
      {SIDES.map(({ side, name, labs: [x, y], belts }) => (
        <button key={side} type="button" className={styles.place} aria-pressed={side === chosen} onClick={() => onChange({ side })}>
          <svg viewBox="0 0 120 64" aria-hidden>
            <path d={FACTORY[side]} fill="var(--line-strong)" />
            <path d={belts} fill="none" stroke="#b8545a" strokeWidth="3" />
            {[0, 1, 2, 3, 4, 5].map((at) => (
              <rect key={at} x={x + (at % 3) * 12} y={y + Math.floor(at / 3) * 9} width="10" height="7.5" rx="1.5" fill="var(--accent)" />
            ))}
          </svg>
          {name}
        </button>
      ))}
    </div>
  );
}
