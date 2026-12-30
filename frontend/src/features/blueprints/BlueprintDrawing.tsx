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
  entityKind,
  fittingTile,
  LARGEST_TILE,
  portLabels,
  startingTile,
  type EntityKind,
} from '../../utils/blueprintView';
import { isSideways } from '../../utils/blueprintPorts';
import type { GameIndex } from '../../utils/gameIndex';
import { COLORS, CONSTRUCTION_AREA, GROUND_OPACITY, iconColor, isBelt, paintBlueprint, PART_LINE, PORT_SPACING, STRIP, TRANSPORT_AREA, type Shape } from './blueprintPainter';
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
      paintBlueprint(context, { content, shapes, labels, groundColor, roboports, book, marks }, { index, sprites, tile, seen });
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
