import { Maximize, ZoomIn, ZoomOut } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type PointerEvent } from 'react';
import { IconButton } from '../../components/Button';
import { useGameIndex } from '../../hooks/useGameData';
import type { MachineState, MapMachine, Place, WorldMap } from '../../types/world';
import { formatInteger, formatPercent } from '../../utils/format';
import styles from './world.module.css';
import {
  boundsOf,
  boxAround,
  fit,
  layersOf,
  machineAt,
  STATE_ORDER,
  STATES,
  toTile,
  zoomAt,
  type Box,
  type Frame,
  type View,
} from './worldMapView';

const ZOOM_STEP = 1.5;
/** From here on single machines are outlined instead of circled. */
const OUTLINE_SCALE = 6;
const MARKER = '#ffffff';
const AREA = '#f0a53a';
const BAD_AREA = '#f2695c';
/** A pointer that moved farther has dragged the map. */
const CLICK_TOLERANCE = 4;
const EMPTY: Box = { left: -10, top: -10, right: 10, bottom: 10 };

interface WorldMapViewProps {
  map: WorldMap;
  surface: number;
  /** Places to point at; the view moves there when they change. */
  places?: Place[];
  /** Where a new factory would stand. The view shows it together with the factory. */
  area?: Rectangle;
  isAreaBad?: boolean;
  /** Called with the tile under a click. */
  onPick?: (place: Place) => void;
}

interface Rectangle {
  x: number;
  y: number;
  width: number;
  height: number;
}

/** All buildings of one surface from above, with machines coloured by what they do most of the time. */
export function WorldMapView({ map, surface, places, area, isAreaBad = false, onPick }: WorldMapViewProps) {
  const index = useGameIndex();
  const canvas = useRef<HTMLCanvasElement>(null);
  const [frame, setFrame] = useState<Frame>();
  /** Nothing until the user moves the map: then it shows the places or everything. */
  const [moved, setMoved] = useState<{ view: View; places?: Place[] }>();
  const [hidden, setHidden] = useState<ReadonlySet<MachineState>>(new Set());
  const [hovered, setHovered] = useState<{ machine: MapMachine; x: number; y: number }>();
  const drag = useRef<Place>(undefined);
  const pressed = useRef<Place>(undefined);

  const layers = useMemo(() => layersOf(map, surface), [map, surface]);
  const machines = useMemo(() => map.machines.filter((machine) => machine.surface === surface), [map, surface]);
  const everything = useMemo(() => {
    const drawn = map.drawing.flatMap(([on, , x, y, width, height]) => (on === surface ? [{ x, y, width, height }] : []));
    return boundsOf([...drawn, ...machines, ...(area ? [area] : [])]) ?? EMPTY;
  }, [map, surface, machines, area]);
  const counts = useMemo(() => {
    const found = new Map<MachineState, number>();
    machines.forEach(({ state }) => found.set(state, (found.get(state) ?? 0) + 1));
    return found;
  }, [machines]);

  const view = useMemo(() => {
    if (!frame) return undefined;
    if (moved && moved.places === places) return moved.view;
    return fit((places && boxAround(places)) ?? everything, frame);
  }, [frame, moved, places, everything]);
  const move = (next: View) => setMoved({ view: next, places });

  useEffect(() => {
    const element = canvas.current;
    if (!element) return;
    const observer = new ResizeObserver(() => setFrame({ width: element.clientWidth, height: element.clientHeight }));
    observer.observe(element);
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    const element = canvas.current;
    const context = element?.getContext('2d');
    if (!element || !context || !view || !frame) return;
    const request = requestAnimationFrame(() => {
      const density = window.devicePixelRatio;
      element.width = frame.width * density;
      element.height = frame.height * density;
      const { scale } = view;
      const left = view.x - frame.width / 2 / scale;
      const top = view.y - frame.height / 2 / scale;
      const right = left + frame.width / scale;
      const bottom = top + frame.height / scale;
      context.scale(density, density);
      // A gap between neighbours, once there is room for it.
      const gap = scale >= 6 ? 1 : 0;
      const least = 1 / density;
      const draw = (x: number, y: number, width: number, height: number) => {
        if (x > right || y > bottom || x + width < left || y + height < top) return;
        context.fillRect((x - left) * scale, (y - top) * scale, Math.max(least, width * scale - gap), Math.max(least, height * scale - gap));
      };
      for (const { color, boxes } of layers) {
        context.fillStyle = color;
        for (let i = 0; i < boxes.length; i += 4) draw(boxes[i] ?? 0, boxes[i + 1] ?? 0, boxes[i + 2] ?? 0, boxes[i + 3] ?? 0);
      }
      for (const state of STATE_ORDER) {
        context.fillStyle = hidden.has(state) ? '#2b2e32' : STATES[state].color;
        for (const machine of machines) if (machine.state === state) draw(machine.x, machine.y, machine.width, machine.height);
      }
      if (area) {
        const color = isAreaBad ? BAD_AREA : AREA;
        const box = [(area.x - left) * scale, (area.y - top) * scale, area.width * scale, area.height * scale] as const;
        context.fillStyle = `${color}40`;
        context.fillRect(...box);
        context.strokeStyle = color;
        context.lineWidth = 2;
        context.strokeRect(...box);
      }
      context.strokeStyle = MARKER;
      context.lineWidth = 2;
      for (const place of places ?? []) {
        const machine = scale >= OUTLINE_SCALE && machineAt(machines, place);
        context.beginPath();
        if (machine) context.rect((machine.x - left) * scale - 1, (machine.y - top) * scale - 1, machine.width * scale + 1, machine.height * scale + 1);
        else context.arc((place.x - left) * scale, (place.y - top) * scale, Math.max(8, 1.5 * scale), 0, 2 * Math.PI);
        context.stroke();
      }
    });
    return () => cancelAnimationFrame(request);
  }, [frame, view, layers, machines, hidden, places, area, isAreaBad]);

  // React listens to the wheel passively, which would also scroll the page.
  useEffect(() => {
    const element = canvas.current;
    if (!element || !view || !frame) return;
    const onWheel = (event: WheelEvent) => {
      event.preventDefault();
      const next = zoomAt(view, frame, { x: event.offsetX, y: event.offsetY }, Math.exp(-event.deltaY * 0.0015));
      setMoved({ view: next, places });
    };
    element.addEventListener('wheel', onWheel, { passive: false });
    return () => element.removeEventListener('wheel', onWheel);
  }, [view, frame, places]);

  const onPointerMove = (event: PointerEvent) => {
    if (!view || !frame) return;
    const at = { x: event.nativeEvent.offsetX, y: event.nativeEvent.offsetY };
    if (drag.current) {
      move({ ...view, x: view.x - (at.x - drag.current.x) / view.scale, y: view.y - (at.y - drag.current.y) / view.scale });
      drag.current = at;
      setHovered(undefined);
      return;
    }
    const machine = machineAt(machines, toTile(view, frame, at));
    setHovered(machine && { machine, ...at });
  };
  const zoom = (factor: number) => view && frame && move(zoomAt(view, frame, { x: frame.width / 2, y: frame.height / 2 }, factor));
  const toggle = (state: MachineState) => {
    const next = new Set(hidden);
    if (!next.delete(state)) next.add(state);
    setHidden(next);
  };

  return (
    <div className={styles.mapPart}>
      <div className={styles.legend}>
        {STATE_ORDER.filter((state) => counts.has(state)).map((state) => (
          <button
            key={state}
            type="button"
            className={styles.legendItem}
            aria-pressed={!hidden.has(state)}
            title={`${STATES[state].hint}. Kliknij, aby przygasić lub pokazać.`}
            onClick={() => toggle(state)}
          >
            <span className={styles.swatch} style={{ background: STATES[state].color }} />
            {STATES[state].label} <span className={styles.muted}>{formatInteger(counts.get(state) ?? 0)}</span>
          </button>
        ))}
      </div>
      <div className={styles.map}>
        <canvas
          ref={canvas}
          aria-label="Mapa fabryki"
          role="img"
          onPointerDown={(event) => {
            event.currentTarget.setPointerCapture(event.pointerId);
            drag.current = { x: event.nativeEvent.offsetX, y: event.nativeEvent.offsetY };
            pressed.current = drag.current;
          }}
          onPointerMove={onPointerMove}
          onPointerUp={({ nativeEvent: { offsetX: x, offsetY: y } }) => {
            const from = pressed.current;
            drag.current = undefined;
            if (onPick && view && frame && from && Math.hypot(x - from.x, y - from.y) <= CLICK_TOLERANCE) onPick(toTile(view, frame, { x, y }));
          }}
          onPointerCancel={() => (drag.current = undefined)}
          onPointerLeave={() => setHovered(undefined)}
        />
        <div className={styles.mapTools}>
          <IconButton icon={ZoomIn} label="Przybliż" onClick={() => zoom(ZOOM_STEP)} />
          <IconButton icon={ZoomOut} label="Oddal" onClick={() => zoom(1 / ZOOM_STEP)} />
          <IconButton icon={Maximize} label="Pokaż całość" onClick={() => frame && move(fit(everything, frame))} />
        </div>
        {hovered && frame && (
          <div
            className={styles.tooltip}
            style={{
              left: Math.min(hovered.x + 14, Math.max(0, frame.width - 250)),
              top: hovered.y > frame.height - 90 ? hovered.y - 80 : hovered.y + 14,
            }}
          >
            <strong>{hovered.machine.recipeId ? index.recipeName(hovered.machine.recipeId) : 'Bez receptury'}</strong>
            <span>{index.machineName(hovered.machine.name)}</span>
            <span>
              {STATES[hovered.machine.state].label}, praca {formatPercent(hovered.machine.working)}
            </span>
          </div>
        )}
      </div>
    </div>
  );
}
