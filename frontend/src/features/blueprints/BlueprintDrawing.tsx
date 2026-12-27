import { Maximize, ZoomIn, ZoomOut } from 'lucide-react';
import { memo, useEffect, useLayoutEffect, useMemo, useRef, useState, type PointerEvent } from 'react';
import { IconButton } from '../../components/Button';
import { useGameIndex } from '../../hooks/useGameData';
import { datasetApi } from '../../services/api';
import type { BlueprintContent, BlueprintPort } from '../../types/blueprint';
import type { IconPosition } from '../../types/gameData';
import {
  beltColor,
  entityKind,
  fittingTile,
  LARGEST_TILE,
  portLabels,
  startingTile,
  type EntityKind,
} from '../../utils/blueprintView';
import styles from './blueprints.module.css';

/** Frame of the dialog around the drawing. */
const MARGINS = 80;
const SCROLLBAR = 14;
const LARGEST = { width: 440, height: 260 };
const NO_PORTS: BlueprintPort[] = [];
const ZOOM_STEP = 1.5;

/** Icons of the connected items stand in a strip above and below the blueprint. */
const STRIP = 34;
const PORT_ICON = 20;
const PORT_SPACING = 23;
/** Smaller icons and arrows would only be noise. */
const SMALLEST_ICON = 9;
const SMALLEST_ARROW = 7;
const SPRITE_SIZE = 64;

const COLORS: Partial<Record<EntityKind, string>> = {
  machine: '#4a4f55',
  splitter: '#e3dccb',
  inserter: '#c97a2c',
  pipe: '#67b0dc',
  beacon: '#6a5a8c',
  other: '#33373b',
};
const LEGEND: { kind: EntityKind; name: string }[] = [
  { kind: 'belt', name: 'taśma' },
  { kind: 'underground', name: 'taśma podziemna' },
  { kind: 'splitter', name: 'rozdzielacz' },
  { kind: 'inserter', name: 'podajnik' },
  { kind: 'pipe', name: 'rura' },
  { kind: 'beacon', name: 'beacon' },
];

interface Shape {
  kind: EntityKind;
  color: string;
  x: number;
  y: number;
  width: number;
  height: number;
  turns: number;
  icon?: IconPosition;
}

/** Sprite sheet of the dataset, once it is loaded. */
function useSprites(datasetId: string) {
  const [sprites, setSprites] = useState<HTMLImageElement>();
  useEffect(() => {
    const image = new Image();
    image.onload = () => setSprites(image);
    image.src = datasetApi.iconsUrl(datasetId);
    return () => {
      image.onload = null;
    };
  }, [datasetId]);
  return sprites;
}

/** Belts touch along their direction, so parallel belts read as lines. */
function paintBelt(context: CanvasRenderingContext2D, { kind, color, x, y, width, height, turns }: Shape, tile: number) {
  context.save();
  context.translate((x + width / 2) * tile, (y + height / 2) * tile);
  context.rotate((turns * Math.PI) / 2);
  const across = turns % 2 === 0 ? width : height;
  const side = (across / 2 - 0.07) * tile;
  const half = tile / 2;
  context.fillStyle = color;
  if (kind === 'splitter') {
    context.fillRect(-side, -half * 0.8, side * 2, half * 1.6);
    context.fillStyle = COLORS.splitter ?? color;
    context.fillRect(-side, -half * 0.35, side * 2, half * 0.7);
  } else {
    context.fillRect(-side, -half, side * 2, tile);
    if (kind === 'underground') {
      context.fillStyle = 'rgb(10 11 12 / 55%)';
      context.fillRect(-side * 0.7, -half, side * 1.4, tile);
    }
  }
  if (kind !== 'splitter' && tile >= SMALLEST_ARROW) {
    context.strokeStyle = kind === 'underground' ? color : 'rgb(10 11 12 / 50%)';
    context.lineWidth = Math.max(1, tile * 0.13);
    context.beginPath();
    context.moveTo(-tile * 0.22, tile * 0.13);
    context.lineTo(0, -tile * 0.13);
    context.lineTo(tile * 0.22, tile * 0.13);
    context.stroke();
  }
  context.restore();
}

interface BlueprintDrawingProps {
  content: BlueprintContent;
  recipes: Record<string, string>;
  /** Belts and pipes to connect, marked with the icons of their items. */
  ports?: BlueprintPort[];
  /** Pixels that the drawing may take. */
  largest?: { width: number; height: number };
}

/**
 * The blueprint seen from above, tile by tile. It is painted on a canvas as large as the frame, which stays in place
 * while the frame scrolls, so blueprints with tens of thousands of entities remain quick.
 */
export const BlueprintDrawing = memo(function BlueprintDrawing({ content, recipes, ports = NO_PORTS, largest = LARGEST }: BlueprintDrawingProps) {
  const index = useGameIndex();
  const sprites = useSprites(index.dataset.id);
  const frame = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  /** Tile that stays in the middle when the zoom changes. */
  const middle = useRef<{ x: number; y: number }>(undefined);
  const dragged = useRef<{ x: number; y: number }>(undefined);

  const strip = ports.length > 0 ? STRIP : 0;
  const room = { width: Math.min(largest.width, window.innerWidth - MARGINS) - SCROLLBAR, height: largest.height - 2 * strip };
  const whole = fittingTile(content, room);
  const [tile, setTile] = useState(() => startingTile(content, room));
  const width = content.width * tile;
  const height = content.height * tile + 2 * strip;

  const shapes = useMemo(() => {
    const groups = new Map(content.machines.map((group) => [group.id, group]));
    return content.drawing.map(({ name, groupId, ...place }): Shape => {
      const group = groupId === undefined ? undefined : groups.get(groupId);
      const kind = entityKind(name, groupId !== undefined);
      const recipe = group && index.recipes.get(group.recipeId ?? recipes[group.id] ?? '');
      const icon = group && ((recipe && index.recipeIcon(recipe)) ?? index.machines.get(group.machineId)?.icon);
      const isBelt = kind === 'belt' || kind === 'underground' || kind === 'splitter';
      return { ...place, kind, icon, color: isBelt ? beltColor(name) : (COLORS[kind] ?? '') };
    });
  }, [content, recipes, index]);
  const labels = useMemo(
    () => [true, false].flatMap((isInput) => portLabels(ports, isInput, tile, PORT_SPACING).map((label) => ({ ...label, isInput }))),
    [ports, tile],
  );

  useLayoutEffect(() => {
    const box = frame.current;
    const target = canvas.current;
    const context = target?.getContext('2d');
    if (!box || !target || !context) return;
    if (middle.current) {
      box.scrollLeft = middle.current.x * tile - box.clientWidth / 2;
      box.scrollTop = middle.current.y * tile + strip - box.clientHeight / 2;
      middle.current = undefined;
    }

    const paintIcon = (icon: IconPosition | undefined, x: number, y: number, size: number) => {
      if (icon && sprites) context.drawImage(sprites, icon.x, icon.y, SPRITE_SIZE, SPRITE_SIZE, x - size / 2, y - size / 2, size, size);
    };
    const paint = () => {
      const { clientWidth, clientHeight, scrollLeft, scrollTop } = box;
      const ratio = window.devicePixelRatio || 1;
      target.width = clientWidth * ratio;
      target.height = clientHeight * ratio;
      target.style.width = `${clientWidth}px`;
      target.style.height = `${clientHeight}px`;
      const left = Math.max(0, (clientWidth - width) / 2) - scrollLeft;
      const top = strip - scrollTop;
      context.setTransform(ratio, 0, 0, ratio, left * ratio, top * ratio);
      context.imageSmoothingQuality = 'high';

      const seen = { left: -left / tile, top: -top / tile, right: (clientWidth - left) / tile, bottom: (clientHeight - top) / tile };
      const visible = shapes.filter(
        ({ x, y, width: across, height: down }) => x + across > seen.left && x < seen.right && y + down > seen.top && y < seen.bottom,
      );
      const gap = Math.min(0.06, 0.5 / tile) * tile;
      for (const shape of visible) {
        if (shape.kind === 'belt' || shape.kind === 'underground' || shape.kind === 'splitter') paintBelt(context, shape, tile);
        else {
          context.fillStyle = shape.color;
          context.fillRect(shape.x * tile + gap, shape.y * tile + gap, shape.width * tile - 2 * gap, shape.height * tile - 2 * gap);
        }
      }
      for (const { icon, x, y, width: across, height: down } of visible) {
        const size = Math.min(across, down) * tile * 0.72;
        if (size >= SMALLEST_ICON) paintIcon(icon, (x + across / 2) * tile, (y + down / 2) * tile, size);
      }

      context.lineWidth = 1;
      context.strokeStyle = '#868b90';
      for (const { itemId, x, isInput, ports: joined } of labels) {
        const edge = isInput ? 0 : content.height * tile;
        const away = isInput ? -1 : 1;
        context.beginPath();
        for (const port of joined) {
          const to = (port.x + 0.5) * tile;
          context.moveTo(x, edge + away * 11);
          context.lineTo(to, edge + away * 4);
          context.lineTo(to, (port.y + (isInput ? 0 : 1)) * tile);
        }
        context.stroke();
        paintIcon(index.items.get(itemId)?.icon, x, edge + away * (STRIP - PORT_ICON / 2 - 2), PORT_ICON);
      }
    };
    paint();
    box.addEventListener('scroll', paint);
    const resized = new ResizeObserver(paint);
    resized.observe(box);
    return () => {
      box.removeEventListener('scroll', paint);
      resized.disconnect();
    };
  }, [shapes, labels, sprites, index, tile, width, strip, content.height]);

  if (content.drawing.length === 0) return <p className={styles.noDrawing}>Podgląd pominięty, bo rysunek jest za duży.</p>;

  const zoomTo = (next: number) => {
    const box = frame.current;
    if (box) middle.current = { x: (box.scrollLeft + box.clientWidth / 2) / tile, y: (box.scrollTop + box.clientHeight / 2 - strip) / tile };
    setTile(Math.min(LARGEST_TILE, Math.max(whole, next)));
  };
  const drag = ({ clientX, clientY, currentTarget }: PointerEvent) => {
    if (!dragged.current) return;
    currentTarget.scrollLeft += dragged.current.x - clientX;
    currentTarget.scrollTop += dragged.current.y - clientY;
    dragged.current = { x: clientX, y: clientY };
  };
  const stopDragging = () => {
    dragged.current = undefined;
  };
  const kinds = new Set(shapes.map(({ kind }) => kind));
  const tierColor = shapes.find(({ kind }) => kind === 'belt')?.color;
  return (
    <div className={styles.drawing}>
      <div
        ref={frame}
        className={styles.frame}
        style={{ height: Math.min(height, largest.height) }}
        role="img"
        aria-label="Podgląd blueprintu"
        tabIndex={0}
        onPointerDown={(event) => {
          if (event.pointerType !== 'mouse' || event.target !== canvas.current) return;
          event.currentTarget.setPointerCapture(event.pointerId);
          dragged.current = { x: event.clientX, y: event.clientY };
        }}
        onPointerMove={drag}
        onPointerUp={stopDragging}
        onPointerCancel={stopDragging}
      >
        <div style={{ width, height, minWidth: '100%' }}>
          <canvas ref={canvas} />
        </div>
      </div>
      <div className={styles.drawingBar}>
        <ul className={styles.legend}>
          {LEGEND.filter(({ kind }) => kinds.has(kind)).map(({ kind, name }) => (
            <li key={kind}>
              <i className={styles[kind]} style={{ '--swatch': COLORS[kind] ?? tierColor } as React.CSSProperties} />
              {name}
            </li>
          ))}
        </ul>
        <IconButton icon={ZoomOut} label="Pomniejsz" disabled={tile <= whole} onClick={() => zoomTo(tile / ZOOM_STEP)} />
        <IconButton icon={ZoomIn} label="Powiększ" disabled={tile >= LARGEST_TILE} onClick={() => zoomTo(tile * ZOOM_STEP)} />
        <IconButton icon={Maximize} label="Pokaż całość" disabled={tile === whole} onClick={() => zoomTo(whole)} />
      </div>
    </div>
  );
});
