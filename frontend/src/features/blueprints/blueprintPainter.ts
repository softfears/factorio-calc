import type { Area, BlueprintBook, BlueprintContent } from '../../types/blueprint';
import type { IconPosition } from '../../types/gameData';
import { alongEdge } from '../../utils/blueprintPorts';
import { beyondEdge, depthOf, type EntityKind, type PortLabel, type Size } from '../../utils/blueprintView';
import type { GameIndex } from '../../utils/gameIndex';

/** Paints a blueprint on a canvas, layer by layer. Knows nothing about the component around it. */

/** Icons of the connected items stand in a strip around the blueprint. */
export const STRIP = 34;
const PORT_ICON = 20;
export const PORT_SPACING = 23;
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

export const COLORS: Partial<Record<EntityKind, string>> = {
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
/** Colours of both areas of a roboport in the game. */
export const TRANSPORT_AREA = { line: '#e08a2e', fill: 'rgb(224 138 46 / 7%)' };
export const CONSTRUCTION_AREA = { line: 'rgb(109 170 76 / 60%)', fill: 'rgb(109 170 76 / 3%)' };

export const PART_LINE = '#f2f0ea';
const PART_LABEL = 28;

/** Faint, so that buildings stand out from it. */
export const GROUND_OPACITY = 0.4;

const MARK = '#e5484d';
export const isBelt = (kind: EntityKind) => kind === 'belt' || kind === 'underground' || kind === 'splitter';

export interface Shape {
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

/** Average colour of an icon, where vivid pixels count more. */
export function iconColor(sprites: HTMLImageElement, { x, y }: IconPosition) {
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

/** What is on the drawing. */
export interface Scene {
  content: BlueprintContent;
  shapes: Shape[];
  labels: PortLabel[];
  groundColor?: string;
  /** Those whose reach is shown. */
  roboports?: Area[];
  book?: BlueprintBook;
  marks?: readonly { x: number; y: number }[];
}

type PaintIcon = (icon: IconPosition | undefined, x: number, y: number, size: number) => void;

function paintShapes(context: CanvasRenderingContext2D, shapes: Shape[], tile: number) {
  const gap = Math.min(0.06, 0.5 / tile) * tile;
  for (const shape of shapes) {
    if (isBelt(shape.kind)) paintBelt(context, shape, tile);
    else if (shape.kind === 'rail') paintTrack(context, shape, tile);
    else {
      context.fillStyle = shape.colors[0] ?? '';
      context.fillRect(shape.x * tile + gap, shape.y * tile + gap, shape.width * tile - 2 * gap, shape.height * tile - 2 * gap);
    }
  }
}

function paintShapeIcons(shapes: Shape[], index: GameIndex, tile: number, paintIcon: PaintIcon) {
  for (const { icon, x, y, width, height } of shapes) {
    const size = Math.min(width, height) * tile * 0.72;
    if (size >= SMALLEST_ICON) paintIcon(icon, (x + width / 2) * tile, (y + height / 2) * tile, size);
  }
  if (tile * BELT_ICON < SMALLEST_ICON) return;
  for (const { kind, items, x, y, turns } of shapes) {
    const [itemId] = items;
    if (kind !== 'belt' || !itemId || items.length > 1 || (turns % 2 === 0 ? y : x) % BELT_ICON_EVERY !== BELT_ICON_EVERY / 2) continue;
    paintIcon(index.items.get(itemId)?.icon, (x + 0.5) * tile, (y + 0.5) * tile, tile * BELT_ICON);
  }
}

function paintReach(context: CanvasRenderingContext2D, roboports: Area[], index: GameIndex, painted: Size, tile: number) {
  const { roboport } = index.dataset;
  if (!roboport) return;
  context.save();
  context.beginPath();
  context.rect(0, 0, painted.width, painted.height);
  context.clip();
  context.lineWidth = 1.5;
  for (const [distance, { line, fill }] of [
    [roboport.constructionDistance, CONSTRUCTION_AREA],
    [roboport.logisticDistance, TRANSPORT_AREA],
  ] as const) {
    context.strokeStyle = line;
    context.fillStyle = fill;
    for (const { x, y, width, height } of roboports) {
      const area = [(x + width / 2 - distance) * tile, (y + height / 2 - distance) * tile, 2 * distance * tile, 2 * distance * tile] as const;
      context.fillRect(...area);
      context.strokeRect(...area);
    }
  }
  context.restore();
}

function paintMarks(context: CanvasRenderingContext2D, marks: readonly { x: number; y: number }[], tile: number) {
  context.lineWidth = 3;
  context.strokeStyle = MARK;
  for (const { x, y } of marks) {
    context.beginPath();
    context.arc(x * tile, y * tile, Math.max(9, 2.5 * tile), 0, 2 * Math.PI);
    context.stroke();
  }
}

function paintLabels(context: CanvasRenderingContext2D, { labels, content }: Scene, index: GameIndex, painted: Size, tile: number, paintIcon: PaintIcon) {
  context.lineWidth = 1;
  context.strokeStyle = '#868b90';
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
}

/**
 * Paints everything in sight. The context is moved to the upper left corner of the blueprint already.
 *
 * @param seen part of the blueprint in the frame, in tiles
 */
export function paintBlueprint(
  context: CanvasRenderingContext2D,
  scene: Scene,
  { index, sprites, tile, seen }: { index: GameIndex; sprites?: HTMLImageElement; tile: number; seen: { left: number; top: number; right: number; bottom: number } },
) {
  const { content, shapes, groundColor, roboports, book, marks } = scene;
  const painted = { width: content.width * tile, height: content.height * tile };
  const paintIcon: PaintIcon = (icon, x, y, size) => {
    if (icon && sprites) context.drawImage(sprites, icon.x, icon.y, SPRITE_SIZE, SPRITE_SIZE, x - size / 2, y - size / 2, size, size);
  };
  const visible = shapes.filter(({ x, y, width, height }) => x + width > seen.left && x < seen.right && y + height > seen.top && y < seen.bottom);
  if (groundColor) {
    context.globalAlpha = GROUND_OPACITY;
    context.fillStyle = groundColor;
    context.fillRect(0, 0, painted.width, painted.height);
    context.globalAlpha = 1;
  }
  paintShapes(context, visible, tile);
  paintShapeIcons(visible, index, tile, paintIcon);
  if (roboports) paintReach(context, roboports, index, painted, tile);
  if (book) paintParts(context, book, content, tile);
  if (marks) paintMarks(context, marks, tile);
  paintLabels(context, scene, index, painted, tile, paintIcon);
}
