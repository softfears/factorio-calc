import type { Picture } from './guideTypes';
import styles from './guide.module.css';

const SIDE = 260;
const MIDDLE = SIDE / 2;
/** From the middle of the crossing to the middle of each track. */
const TRACK = 16;
/** From the middle of the crossing to the signals. */
const SIGNAL = 52;
const LANES = [0, 90, 180, 270];

/** Two double tracks that cross. Trains keep to the right, so the drawing of one entrance is turned four times. */
function Crossing() {
  return (
    <figure className={styles.picture}>
      <svg viewBox={`0 0 ${SIDE} ${SIDE}`} width={SIDE} height={SIDE} role="img" aria-label="Skrzyżowanie dwóch linii: sygnały łańcuchowe na wjazdach, zwykłe na zjazdach">
        <g transform={`translate(${MIDDLE} ${MIDDLE})`}>
          <rect x={-SIGNAL + 6} y={-SIGNAL + 6} width={2 * SIGNAL - 12} height={2 * SIGNAL - 12} className={styles.junction} />
          {LANES.map((angle) => (
            <g key={angle} transform={`rotate(${angle})`}>
              <path d={`M${TRACK} ${MIDDLE}V${-MIDDLE}`} className={styles.track} />
              <path d={`M${TRACK - 6} ${MIDDLE - 22}l6-8 6 8M${TRACK - 6} ${-MIDDLE + 30}l6-8 6 8`} className={styles.trackArrow} />
            </g>
          ))}
          {LANES.map((angle) => (
            <g key={angle} transform={`rotate(${angle})`}>
              <rect x={TRACK + 10} y={SIGNAL - 6} width={12} height={12} className={styles.chainSignal} />
              <circle cx={TRACK + 16} cy={-SIGNAL} r={6} className={styles.railSignal} />
            </g>
          ))}
        </g>
      </svg>
      <figcaption>
        <span>
          <svg width={14} height={14} aria-hidden>
            <rect x={1} y={1} width={12} height={12} className={styles.chainSignal} />
          </svg>
          sygnał łańcuchowy na wjeździe
        </span>
        <span>
          <svg width={14} height={14} aria-hidden>
            <circle cx={7} cy={7} r={6} className={styles.railSignal} />
          </svg>
          zwykły sygnał na zjeździe
        </span>
      </figcaption>
    </figure>
  );
}

/** Both squares of a roboport, two pixels per tile. */
function RoboportReach() {
  return (
    <figure className={styles.picture}>
      <svg viewBox="0 0 240 240" width={240} height={240} role="img" aria-label="Zasięg roboportu: zielony kwadrat 110 na 110 pól, w nim pomarańczowy 50 na 50">
        <rect x={10} y={10} width={220} height={220} className={styles.construction} />
        <rect x={70} y={70} width={100} height={100} className={styles.transport} />
        <rect x={115} y={115} width={10} height={10} className={styles.station} />
        <text x={120} y={34}>budowa i naprawa 110×110</text>
        <text x={120} y={92}>noszenie 50×50</text>
      </svg>
    </figure>
  );
}

const PICTURES: Record<Picture, () => React.ReactNode> = { crossing: Crossing, roboport: RoboportReach };

export function PictureBlock({ picture, text }: { picture: Picture; text: string }) {
  const Drawing = PICTURES[picture];
  return (
    <div className={`${styles.layout} ${styles.beside}`}>
      <Drawing />
      <div className={styles.layoutText}>
        <p>{text}</p>
      </div>
    </div>
  );
}
