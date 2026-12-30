import { Maximize, ZoomIn, ZoomOut } from 'lucide-react';
import { memo, useEffect, useLayoutEffect, useMemo, useRef, useState, type PointerEvent } from 'react';
import { IconButton } from '../../components/Button';
import { useGameIndex } from '../../hooks/useGameData';
import { datasetApi } from '../../services/api';
import type { Area, BlueprintBook, BlueprintContent, BlueprintPort, Edge, LaboratoryBlock, MachineGroup } from '../../types/blueprint';
import type { IconPosition } from '../../types/gameData';
import { beltItems } from '../../utils/beltItems';
import {
  beltColor,
  beyondEdge,
  depthOf,
  entityKind,
  fittingTile,
  LARGEST_TILE,
  portLabels,
  startingTile,
  type EntityKind,
} from '../../utils/blueprintView';
import { alongEdge, isSideways } from '../../utils/blueprintPorts';
import type { GameIndex } from '../../utils/gameIndex';
import { LaboratoryMover } from './LaboratoryMover';
import styles from './blueprints.module.css';

/** Frame of the dialog around the drawing. */
const MARGINS = 80;
const SCROLLBAR = 14;
const LARGEST = { width: 440, height: 260 };
const NO_PORTS: BlueprintPort[] = [];
const EDGES: Edge[] = ['NORTH', 'EAST', 'SOUTH', 'WEST'];
/** Drawn with the icon of the building itself. */
const WITH_OWN_ICON = new Set<EntityKind>(['turret', 'roboport', 'store', 'offer', 'order']);
const ZOOM_STEP = 1.5;

/** Icons of the connected items stand in a strip around the blueprint. */
const STRIP = 34;
const PORT_ICON = 20;
const PORT_SPACING = 23;
/** Smaller icons and arrows would only be noise. */
const SMALLEST_ICON = 9;
const SMALLEST_ARROW = 7;
const SPRITE_SIZE = 64;
/** Along a belt its item is repeated, as far apart as this many tiles. */
const BELT_ICON_EVERY = 14;
const BELT_ICON = 1.7;
/** Belts keep this brightness, so that coal does not vanish and plates do not dazzle. */
const DARKEST = 105;
const BRIGHTEST = 175;

const COLORS: Partial<Record<EntityKind, string>> = {
  machine: '#4a4f55',
  splitter: '#e3dccb',
  inserter: '#b8a05a',
  pipe: '#67b0dc',
  heat: '#c06a3a',
  accumulator: '#4f7f6a',
  beacon: '#6a5a8c',
  roboport: '#d9822b',
  store: '#d8c24a',
  offer: '#c0503c',
  order: '#4a86b8',
  rail: '#6f675c',
  locomotive: '#c9b458',
  wagon: '#8f7b5a',
  turret: '#8c4a42',
  wall: '#9a958b',
  mine: '#b5763a',
  other: '#33373b',
};
/** Swatch of belts when their colours stand for items. */
const NEUTRAL_BELT = '#868b90';
const LEGEND: { kind: EntityKind; name: string }[] = [
  { kind: 'belt', name: 'taśma' },
  { kind: 'underground', name: 'taśma podziemna' },
  { kind: 'splitter', name: 'rozdzielacz' },
  { kind: 'inserter', name: 'podajnik' },
  { kind: 'pipe', name: 'rura' },
  { kind: 'rail', name: 'tory' },
  { kind: 'locomotive', name: 'lokomotywa' },
  { kind: 'wagon', name: 'wagon' },
  { kind: 'heat', name: 'rura cieplna' },
  { kind: 'accumulator', name: 'akumulator' },
  { kind: 'beacon', name: 'beacon' },
  { kind: 'roboport', name: 'roboport' },
  { kind: 'store', name: 'magazyn części' },
  { kind: 'offer', name: 'skrzynia, z której biorą roboty' },
  { kind: 'order', name: 'skrzynia, do której przynoszą' },
  { kind: 'turret', name: 'wieżyczka' },
  { kind: 'wall', name: 'mur i bramy' },
  { kind: 'mine', name: 'mina' },
];

/** Colours of both areas of a roboport in the game. */
const TRANSPORT_AREA = { line: '#e08a2e', fill: 'rgb(224 138 46 / 7%)' };
const CONSTRUCTION_AREA = { line: 'rgb(109 170 76 / 60%)', fill: 'rgb(109 170 76 / 3%)' };

const PART_LINE = '#f2f0ea';
const PART_LABEL = 28;

/** Faint, so that buildings stand out from it. */
const GROUND_OPACITY = 0.4;

const MARK = '#e5484d';
const isBelt = (kind: EntityKind) => kind === 'belt' || kind === 'underground' || kind === 'splitter';

interface Shape {
  name: string;
  kind: EntityKind;
  /** Two for a belt with a different item on each side. */
  colors: string[];
  items: string[];
  x: number;
  y: number;
  width: number;
  height: number;
  turns: number;
  track?: number;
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

/** What a furnace makes from the item, because its recipe is not set in the game. */
function smeltingOf(index: GameIndex, machineId: string, itemId: string) {
  const categories = index.machines.get(machineId)?.categories ?? [];
  return index
    .recipesConsuming(itemId)
    .find((recipe) => recipe.kind !== 'RESEARCH' && recipe.ingredients.length === 1 && recipe.categories.some((category) => categories.includes(category)));
}

/** Average colour of an icon, where vivid pixels count more. */
function iconColor(sprites: HTMLImageElement, { x, y }: IconPosition) {
  const context = new OffscreenCanvas(16, 16).getContext('2d');
  if (!context) return undefined;
  context.drawImage(sprites, x, y, SPRITE_SIZE, SPRITE_SIZE, 0, 0, 16, 16);
  const { data } = context.getImageData(0, 0, 16, 16);
  const sum = [0, 0, 0];
  let total = 0;
  for (let at = 0; at < data.length; at += 4) {
    const pixel = [data[at] ?? 0, data[at + 1] ?? 0, data[at + 2] ?? 0];
    const weight = (data[at + 3] ?? 0) * (10 + Math.max(...pixel) - Math.min(...pixel));
    total += weight;
    pixel.forEach((value, channel) => (sum[channel] = (sum[channel] ?? 0) + value * weight));
  }
  const highest = Math.max(...sum);
  if (highest === 0) return undefined;
  const scale = Math.min(BRIGHTEST, Math.max(DARKEST, highest / total)) / highest;
  return `rgb(${sum.map((value) => Math.round(value * scale)).join(' ')})`;
}

/** Belts touch along their direction, so parallel belts read as lines. */
function paintBelt(context: CanvasRenderingContext2D, { kind, colors, x, y, width, height, turns }: Shape, tile: number) {
  context.save();
  context.translate((x + width / 2) * tile, (y + height / 2) * tile);
  context.rotate((turns * Math.PI) / 2);
  const across = turns % 2 === 0 ? width : height;
  const side = (across / 2 - 0.07) * tile;
  const half = tile / 2;
  const [color = '', second] = colors;
  context.fillStyle = color;
  if (kind === 'splitter') {
    context.fillRect(-side, -half * 0.8, side * 2, half * 1.6);
    context.fillStyle = COLORS.splitter ?? color;
    context.fillRect(-side, -half * 0.35, side * 2, half * 0.7);
  } else {
    context.fillRect(-side, -half, side * 2, tile);
    if (second) {
      context.fillStyle = second;
      context.fillRect(0, -half, side, tile);
    }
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

/** Where a track enters a curved piece and where it leaves, counted from its middle, for the turn from north to east. */
const CURVES: Record<string, [number, number, number, number]> = {
  'curved-rail-a/2': [0, 2, 1, -3],
  'curved-rail-a/0': [-3, 1, 2, 0],
  'curved-rail-b/2': [-1, 2, 2, -2],
  'curved-rail-b/0': [-2, 2, 2, -1],
};
/** Direction of those pieces in sixteenths of a turn. */
const CURVE_STARTS: Record<string, number> = { 2: 2, 0: 12 };
const TRACK_WIDTH = 1.7;

/** Ballast, and the two rails when there is room for them. */
function paintTrack(context: CanvasRenderingContext2D, { colors, x, y, width, height, name, track = 0 }: Shape, tile: number) {
  const kind = track % 4;
  const curve = CURVES[`${name}/${kind}`];
  context.save();
  context.translate((x + width / 2) * tile, (y + height / 2) * tile);
  context.beginPath();
  if (curve) {
    const [fromX, fromY, toX, toY] = curve;
    context.rotate((((track - (CURVE_STARTS[kind] ?? 0)) / 4) * Math.PI) / 2);
    context.moveTo(fromX * tile, fromY * tile);
    context.lineTo(toX * tile, toY * tile);
  } else {
    context.rotate((track * Math.PI) / 8);
    // A diagonal piece is as long as the diagonal of its two tiles.
    const half = kind === 0 ? tile : tile * Math.SQRT2;
    context.moveTo(0, -half);
    context.lineTo(0, half);
  }
  context.strokeStyle = colors[0] ?? '';
  context.lineWidth = TRACK_WIDTH * tile;
  context.stroke();
  if (tile >= SMALLEST_ARROW) {
    context.strokeStyle = 'rgb(10 11 12 / 45%)';
    context.lineWidth = 1.1 * tile;
    context.stroke();
    context.strokeStyle = colors[0] ?? '';
    context.lineWidth = 0.8 * tile;
    context.stroke();
  }
  context.restore();
}

/** Borders of the parts that are pasted one by one, and the number of each in its corner. */
function paintParts(context: CanvasRenderingContext2D, { size, parts }: BlueprintBook, content: BlueprintContent, tile: number) {
  context.save();
  context.lineWidth = 2;
  context.font = '700 18px "Titillium Web", sans-serif';
  context.textAlign = 'center';
  context.textBaseline = 'middle';
  parts.forEach(({ column, row }, index) => {
    const x = column * size;
    const y = row * size;
    context.strokeStyle = PART_LINE;
    context.setLineDash([8, 5]);
    context.strokeRect(x * tile, y * tile, Math.min(size, content.width - x) * tile, Math.min(size, content.height - y) * tile);
    context.fillStyle = PART_LINE;
    context.fillRect(x * tile, y * tile, PART_LABEL, PART_LABEL);
    context.fillStyle = '#17181a';
    context.fillText(String(index + 1), x * tile + PART_LABEL / 2, y * tile + PART_LABEL / 2 + 1);
  });
  context.restore();
}

interface BlueprintDrawingProps {
  content: BlueprintContent;
  recipes: Record<string, string>;
  /** Belts and pipes to connect, marked with the icons of their items. */
  ports?: BlueprintPort[];
  /** Icon of the item that covers the ground. */
  ground?: IconPosition;
  /** Pixels that the drawing may take. */
  largest?: { width: number; height: number };
  /** Its parts are marked with their numbers. */
  book?: BlueprintBook;
  /** Those whose reach is shown. */
  roboports?: Area[];
  laboratories?: LaboratoryBlock;
  /** Places to point at. */
  marks?: readonly { x: number; y: number }[];
  /** With a new one the laboratories return to where they are drawn. */
  laboratoriesKey?: string;
  /** New place of the laboratories, counted from the upper left corner of the factory without them. */
  onMoveLaboratories?: (x: number, y: number) => void;
}

/**
 * The blueprint seen from above, tile by tile. It is painted on a canvas as large as the frame, which stays in place
 * while the frame scrolls, so blueprints with tens of thousands of entities remain quick.
 */
export const BlueprintDrawing = memo(function BlueprintDrawing({ content, recipes, ports = NO_PORTS, ground, largest = LARGEST, book, roboports, laboratories, laboratoriesKey, marks, onMoveLaboratories }: BlueprintDrawingProps) {
  const index = useGameIndex();
  const sprites = useSprites(index.dataset.id);
  const frame = useRef<HTMLDivElement>(null);
  const canvas = useRef<HTMLCanvasElement>(null);
  /** Tile that stays in the middle when the zoom changes. */
  const middle = useRef<{ x: number; y: number }>(undefined);
  const dragged = useRef<{ x: number; y: number }>(undefined);

  const strip = ports.length > 0 ? STRIP : 0;
  const sideStrip = ports.some(({ edge }) => isSideways(edge)) ? STRIP : 0;
  const room = { width: Math.min(largest.width, window.innerWidth - MARGINS) - SCROLLBAR - 2 * sideStrip, height: largest.height - 2 * strip };
  const whole = fittingTile(content, room);
  const [chosenTile, setTile] = useState(() => startingTile(content, room));
  // The factory may have become smaller since then.
  const tile = Math.max(whole, chosenTile);
  const width = content.width * tile + 2 * sideStrip;
  const height = content.height * tile + 2 * strip;

  const shapes = useMemo(() => {
    const groups = new Map(content.machines.map((group) => [group.id, group]));
    const recipeOf = (group: MachineGroup | undefined) =>
      group && index.recipes.get(group.recipeId ?? recipes[group.id] ?? group.suggestedRecipeId ?? '');
    const carried = beltItems(content.drawing, ports, (groupId, received) => {
      const group = groups.get(groupId);
      const recipe = recipeOf(group) ?? (group && received ? smeltingOf(index, group.machineId, received) : undefined);
      return (recipe?.products ?? []).map(({ item }) => item).filter((item) => !index.isFluid(item));
    });
    const itemColors = new Map(
      [...new Set([...carried.values()].flat())].map((itemId) => {
        const icon = index.items.get(itemId)?.icon;
        return [itemId, sprites && icon && iconColor(sprites, icon)];
      }),
    );
    return content.drawing.map((entity): Shape => {
      const { name, groupId, ...place } = entity;
      const group = groupId === undefined ? undefined : groups.get(groupId);
      const kind = entityKind(name, groupId !== undefined);
      const recipe = recipeOf(group);
      const recipeIcon = group && ((recipe && index.recipeIcon(recipe)) ?? index.machines.get(group.machineId)?.icon);
      const icon = recipeIcon ?? (WITH_OWN_ICON.has(kind) ? index.items.get(name)?.icon : undefined);
      const items = carried.get(entity) ?? [];
      const colors = isBelt(kind) ? items.map((itemId) => itemColors.get(itemId) ?? beltColor(name)) : [COLORS[kind] ?? ''];
      return { ...place, name, kind, icon, items, colors: colors.length > 0 ? colors : [beltColor(name)] };
    });
  }, [content, ports, recipes, index, sprites]);
  const groundColor = useMemo(() => sprites && ground && iconColor(sprites, ground), [sprites, ground]);
  const labels = useMemo(
    () => EDGES.flatMap((edge) => portLabels(ports, edge, tile, PORT_SPACING)),
    [ports, tile],
  );

  useLayoutEffect(() => {
    const box = frame.current;
    const target = canvas.current;
    const context = target?.getContext('2d');
    if (!box || !target || !context) return;
    if (middle.current) {
      box.scrollLeft = middle.current.x * tile + sideStrip - box.clientWidth / 2;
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
      const left = Math.max(0, (clientWidth - width) / 2) + sideStrip - scrollLeft;
      const top = strip - scrollTop;
      context.setTransform(ratio, 0, 0, ratio, left * ratio, top * ratio);
      context.imageSmoothingQuality = 'high';

      const seen = { left: -left / tile, top: -top / tile, right: (clientWidth - left) / tile, bottom: (clientHeight - top) / tile };
      const visible = shapes.filter(
        ({ x, y, width: across, height: down }) => x + across > seen.left && x < seen.right && y + down > seen.top && y < seen.bottom,
      );
      if (groundColor) {
        context.globalAlpha = GROUND_OPACITY;
        context.fillStyle = groundColor;
        context.fillRect(0, 0, content.width * tile, content.height * tile);
        context.globalAlpha = 1;
      }
      const gap = Math.min(0.06, 0.5 / tile) * tile;
      for (const shape of visible) {
        if (isBelt(shape.kind)) paintBelt(context, shape, tile);
        else if (shape.kind === 'rail') paintTrack(context, shape, tile);
        else {
          context.fillStyle = shape.colors[0] ?? '';
          context.fillRect(shape.x * tile + gap, shape.y * tile + gap, shape.width * tile - 2 * gap, shape.height * tile - 2 * gap);
        }
      }
      for (const { icon, x, y, width: across, height: down } of visible) {
        const size = Math.min(across, down) * tile * 0.72;
        if (size >= SMALLEST_ICON) paintIcon(icon, (x + across / 2) * tile, (y + down / 2) * tile, size);
      }
      if (tile * BELT_ICON >= SMALLEST_ICON) {
        for (const { kind, items, x, y, turns } of visible) {
          const [itemId] = items;
          if (kind !== 'belt' || !itemId || items.length > 1 || (turns % 2 === 0 ? y : x) % BELT_ICON_EVERY !== BELT_ICON_EVERY / 2) continue;
          paintIcon(index.items.get(itemId)?.icon, (x + 0.5) * tile, (y + 0.5) * tile, tile * BELT_ICON);
        }
      }

      const { roboport } = index.dataset;
      if (roboports && roboport) {
        context.save();
        context.beginPath();
        context.rect(0, 0, content.width * tile, content.height * tile);
        context.clip();
        context.lineWidth = 1.5;
        for (const [distance, { line, fill }] of [
          [roboport.constructionDistance, CONSTRUCTION_AREA],
          [roboport.logisticDistance, TRANSPORT_AREA],
        ] as const) {
          context.strokeStyle = line;
          context.fillStyle = fill;
          for (const { x, y, width: across, height: down } of roboports) {
            const area = [(x + across / 2 - distance) * tile, (y + down / 2 - distance) * tile, 2 * distance * tile, 2 * distance * tile] as const;
            context.fillRect(...area);
            context.strokeRect(...area);
          }
        }
        context.restore();
      }

      if (book) paintParts(context, book, content, tile);

      if (marks) {
        context.lineWidth = 3;
        context.strokeStyle = MARK;
        for (const { x, y } of marks) {
          context.beginPath();
          context.arc(x * tile, y * tile, Math.max(9, 2.5 * tile), 0, 2 * Math.PI);
          context.stroke();
        }
      }

      context.lineWidth = 1;
      context.strokeStyle = '#868b90';
      const painted = { width: content.width * tile, height: content.height * tile };
      for (const { itemId, at, edge, ports: joined } of labels) {
        context.beginPath();
        for (const port of joined) {
          const to = (alongEdge(port) + 0.5) * tile;
          context.moveTo(...beyondEdge(edge, at, 11, painted));
          context.lineTo(...beyondEdge(edge, to, 4, painted));
          context.lineTo(...beyondEdge(edge, to, -depthOf(port, content) * tile, painted));
        }
        context.stroke();
        paintIcon(index.items.get(itemId)?.icon, ...beyondEdge(edge, at, STRIP - PORT_ICON / 2 - 2, painted), PORT_ICON);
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
  }, [shapes, labels, sprites, index, tile, width, strip, sideStrip, content, groundColor, roboports, book, marks]);

  if (content.drawing.length === 0) return <p className={styles.noDrawing}>Podgląd pominięty, bo ten blueprint ma za dużo elementów do narysowania. Sam blueprint jest kompletny.</p>;

  const zoomTo = (next: number) => {
    const box = frame.current;
    if (box) middle.current = { x: (box.scrollLeft + box.clientWidth / 2 - sideStrip) / tile, y: (box.scrollTop + box.clientHeight / 2 - strip) / tile };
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
  const followsItems = shapes.some(({ kind, items }) => kind === 'belt' && items.length > 0);
  const swatch = !followsItems && content.beltId ? beltColor(content.beltId) : NEUTRAL_BELT;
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
        <div className={styles.painted} style={{ width, height, minWidth: '100%' }}>
          <canvas ref={canvas} />
          {laboratories && onMoveLaboratories && (
            <LaboratoryMover
              key={`${laboratories.laboratories.x} ${laboratories.laboratories.y} ${tile} ${laboratoriesKey}`}
              block={laboratories}
              tile={tile}
              left={`calc(max(0px, (100% - ${width}px) / 2) + ${sideStrip}px)`}
              top={strip}
              onMove={onMoveLaboratories}
            />
          )}
        </div>
      </div>
      <div className={styles.drawingBar}>
        <ul className={styles.legend}>
          {LEGEND.filter(({ kind }) => kinds.has(kind)).map(({ kind, name }) => (
            <li key={kind}>
              <i className={styles[kind]} style={{ '--swatch': COLORS[kind] ?? swatch } as React.CSSProperties} />
              {name}
            </li>
          ))}
          {groundColor && (
            <li>
              <i style={{ '--swatch': groundColor, opacity: GROUND_OPACITY } as React.CSSProperties} />
              podłoże
            </li>
          )}
          {roboports && (
            <>
              <li>
                <i style={{ '--swatch': TRANSPORT_AREA.line } as React.CSSProperties} />
                zasięg transportu
              </li>
              <li>
                <i style={{ '--swatch': CONSTRUCTION_AREA.line } as React.CSSProperties} />
                zasięg naprawy i budowy
              </li>
            </>
          )}
          {book && (
            <li>
              <i style={{ '--swatch': PART_LINE } as React.CSSProperties} />
              numer i granica części
            </li>
          )}
          {followsItems && <li>kolor taśmy: przedmiot, który wiezie</li>}
        </ul>
        <IconButton icon={ZoomOut} label="Pomniejsz" disabled={tile <= whole} onClick={() => zoomTo(tile / ZOOM_STEP)} />
        <IconButton icon={ZoomIn} label="Powiększ" disabled={tile >= LARGEST_TILE} onClick={() => zoomTo(tile * ZOOM_STEP)} />
        <IconButton icon={Maximize} label="Pokaż całość" disabled={tile === whole} onClick={() => zoomTo(whole)} />
      </div>
    </div>
  );
});
