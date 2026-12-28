import { useState, type KeyboardEvent, type PointerEvent } from 'react';
import type { LaboratoryBlock } from '../../types/blueprint';
import { cx } from '../../utils/classNames';
import styles from './blueprints.module.css';

const STEPS: Record<string, [x: number, y: number]> = { ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1] };
/** Tiles that an arrow key moves the block together with Shift. */
const LONG_STEP = 10;

interface LaboratoryMoverProps {
  block: LaboratoryBlock;
  /** Pixels per tile. */
  tile: number;
  /** Corner of the drawing inside the frame. */
  left: string;
  top: number;
  onMove: (x: number, y: number) => void;
}

/** Frame around the laboratories that the player drags to another place. The factory is laid out anew when it is dropped. */
export function LaboratoryMover({ block: { laboratories, factory }, tile, left, top, onMove }: LaboratoryMoverProps) {
  /** Tiles from the present place. */
  const [moved, setMoved] = useState({ x: 0, y: 0 });
  /** Pointer and corner of the frame in the window when dragging began. */
  const [grip, setGrip] = useState<{ x: number; y: number; left: number; top: number }>();

  const finish = (by: { x: number; y: number }) => {
    if (by.x !== 0 || by.y !== 0) onMove(laboratories.x - factory.x + by.x, laboratories.y - factory.y + by.y);
  };
  const grab = (event: PointerEvent) => {
    const { left, top } = event.currentTarget.getBoundingClientRect();
    event.stopPropagation();
    event.currentTarget.setPointerCapture(event.pointerId);
    setGrip({ x: event.clientX, y: event.clientY, left, top });
  };
  const drag = ({ clientX, clientY }: PointerEvent) => {
    if (grip) setMoved({ x: Math.round((clientX - grip.x) / tile), y: Math.round((clientY - grip.y) / tile) });
  };
  const press = (event: KeyboardEvent) => {
    const step = STEPS[event.key];
    if (step) {
      event.preventDefault();
      const tiles = event.shiftKey ? LONG_STEP : 1;
      setMoved({ x: moved.x + step[0] * tiles, y: moved.y + step[1] * tiles });
    } else if (event.key === 'Enter') {
      event.preventDefault();
      finish(moved);
    }
  };

  const place = grip
    ? { left: grip.left + moved.x * tile, top: grip.top + moved.y * tile }
    : { left: `calc(${left} + ${(laboratories.x + moved.x) * tile}px)`, top: top + (laboratories.y + moved.y) * tile };
  return (
    <button
      type="button"
      className={cx(styles.mover, grip && styles.moving)}
      style={{ ...place, width: laboratories.width * tile, height: laboratories.height * tile }}
      aria-label="Laboratoria. Przeciągnij albo przesuń strzałkami i zatwierdź klawiszem Enter."
      title="Przeciągnij laboratoria w inne miejsce"
      onPointerDown={grab}
      onPointerMove={drag}
      onPointerUp={() => {
        setGrip(undefined);
        if (grip) finish(moved);
      }}
      onPointerCancel={() => {
        setGrip(undefined);
        setMoved({ x: 0, y: 0 });
      }}
      onKeyDown={press}
    />
  );
}
