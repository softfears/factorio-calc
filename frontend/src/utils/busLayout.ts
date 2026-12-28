import type { FactoryLayout, LayoutEdge, LayoutNode } from '../types/layout';
import type { BusSide } from '../types/plan';
import { arrangeApart, arrangeInLayers, type Size } from './layers';
import { isBus, laneHeight } from './bus';
import { isLab } from './research';
import { separateSmelting } from './smeltingGroup';

/** Common practice: four belts side by side, then a gap, with at most two items in a group. */
const BELTS_IN_GROUP = 4;
const ITEMS_IN_GROUP = 2;
/** Lanes of one group touch and look like one bed of belts. */
const LANE_GAP = 0;
const GROUP_GAP = 40;
const SUPPLY_GAP = 220;
const BUS_TO_BLOCKS = 110;
/** Leaves room for the branches of the next block. */
const BLOCK_GAP = 230;
const FIRST_BLOCK = 230;

type SizeOf = (nodeId: string) => Size;

interface Block {
  nodes: LayoutNode[];
  edges: LayoutEdge[];
  /** Lanes the block takes from and lanes it feeds. */
  takes: Set<string>;
  feeds: Set<string>;
  /** Smelting that is kept apart stands at the head of the bus, whatever it is connected to. */
  isSmelting: boolean;
  /** Takes something straight from that smelting. */
  usesSmelting: boolean;
  /** Laboratories take packs straight from many blocks and stand behind all of them. */
  hasLabs: boolean;
}

/** Elements connected without the bus belong together. */
function findBlocks(layout: FactoryLayout, lanes: ReadonlySet<string>, smelting: ReadonlySet<string>): Block[] {
  const parent = new Map<string, string>();
  const root = (id: string): string => {
    const up = parent.get(id) ?? id;
    return up === id ? id : root(up);
  };
  const labs = new Set(layout.nodes.filter(isLab).map(({ id }) => id));
  const deliveries = new Set(layout.nodes.filter(({ type }) => type === 'SOURCE').map(({ id }) => id));
  const isDirect = ({ source, target }: LayoutEdge) =>
    !lanes.has(source) && !lanes.has(target) && smelting.has(source) === smelting.has(target) && (!labs.has(target) || deliveries.has(source));
  const direct = layout.edges.filter(isDirect);
  direct.forEach((edge) => parent.set(root(edge.source), root(edge.target)));

  const blocks = new Map<string, Block>();
  for (const node of layout.nodes) {
    if (lanes.has(node.id)) continue;
    const block = blocks.get(root(node.id)) ?? { nodes: [], edges: [], takes: new Set(), feeds: new Set(), isSmelting: smelting.has(node.id), usesSmelting: false, hasLabs: false };
    block.nodes.push(node);
    if (labs.has(node.id)) block.hasLabs = true;
    blocks.set(root(node.id), block);
  }
  direct.forEach((edge) => blocks.get(root(edge.source))?.edges.push(edge));
  for (const edge of layout.edges) {
    if (lanes.has(edge.source)) blocks.get(root(edge.target))?.takes.add(edge.source);
    if (lanes.has(edge.target)) blocks.get(root(edge.source))?.feeds.add(edge.target);
    const block = blocks.get(root(edge.target));
    if (block && smelting.has(edge.source) && !smelting.has(edge.target)) block.usesSmelting = true;
  }
  return [...blocks.values()];
}

/** A block comes after the blocks that supply its lanes. A loop is entered at its first block. */
function inOrderOfSupply(blocks: Block[]): Block[] {
  const waiting = [...blocks];
  const ordered: Block[] = [];
  while (waiting.length > 0) {
    const isReady = (block: Block) =>
      !waiting.some((other) => other !== block && [...other.feeds].some((lane) => block.takes.has(lane)));
    const next = Math.max(0, waiting.findIndex(isReady));
    ordered.push(...waiting.splice(next, 1));
  }
  return ordered;
}

function placeLanes(lanes: LayoutNode[]): { placed: LayoutNode[]; height: number } {
  let y = 0;
  let belts = 0;
  let items = 0;
  const placed = lanes.map((lane) => {
    const lines = lane.lines ?? 1;
    if (items > 0) {
      const isFull = items === ITEMS_IN_GROUP || belts + lines > BELTS_IN_GROUP;
      y += isFull ? GROUP_GAP : LANE_GAP;
      if (isFull) belts = items = 0;
    }
    belts += lines;
    items += 1;
    const top = y;
    y += laneHeight(lane.lines);
    return { ...lane, x: 0, y: top };
  });
  return { placed, height: y };
}

/**
 * Raw materials and smelting stand at the beginning of the bus. Production blocks follow on the chosen side or on both,
 * each one after the blocks that make its ingredients. The drawn bus runs to the right and the one on the game's map
 * down, so what is above here is right of the bus there.
 */
export function arrangeAlongBus(layout: FactoryLayout, sizeOf: SizeOf, busSide: BusSide = 'BOTH'): FactoryLayout {
  const lanes = layout.nodes.filter(isBus);
  const smelting = separateSmelting(layout);
  const blocks = findBlocks(layout, new Set(lanes.map(({ id }) => id)), smelting);
  const placed = new Map<string, { x: number; y: number }>();
  const place = (nodes: LayoutNode[], x: number, y: number) =>
    nodes.forEach((node) => placed.set(node.id, { x: Math.round(node.x + x), y: Math.round(node.y + y) }));

  const isSupply = ({ takes, isSmelting, usesSmelting, hasLabs }: Block) => !hasLabs && (isSmelting || (takes.size === 0 && !usesSmelting));
  const supply = blocks.filter(isSupply);
  const consumers = [
    ...inOrderOfSupply(blocks.filter((block) => !isSupply(block) && !block.hasLabs)),
    ...blocks.filter(({ hasLabs }) => hasLabs),
  ];
  const head = arrangeApart(supply.flatMap(({ nodes }) => nodes), supply.flatMap(({ edges }) => edges), sizeOf, (id) => smelting.has(id), 'DOWN');

  /** Lanes follow the order of what feeds them, so lines from the furnaces do not cross. */
  const headY = new Map(head.nodes.map((node) => [node.id, node.y]));
  const rank = (lane: LayoutNode): number => {
    const feeders = layout.edges.filter((edge) => edge.target === lane.id).flatMap((edge) => headY.get(edge.source) ?? []);
    if (feeders.length > 0) return feeders.reduce((sum, y) => sum + y, 0) / feeders.length;
    const block = consumers.findIndex(({ feeds }) => feeds.has(lane.id));
    return head.height + 1 + (block < 0 ? consumers.length : block);
  };
  const bus = placeLanes(lanes.map((lane) => ({ lane, at: rank(lane) })).sort((a, b) => a.at - b.at).map(({ lane }) => lane));
  bus.placed.forEach((lane) => placed.set(lane.id, lane));
  place(head.nodes, -SUPPLY_GAP - head.width, (bus.height - head.height) / 2);

  const free = { above: FIRST_BLOCK, below: FIRST_BLOCK };
  const suppliedFrom = new Map<string, number>();
  for (const block of consumers) {
    const { nodes, width, height } = arrangeInLayers(block.nodes, block.edges, sizeOf);
    const earliest = Math.max(block.hasLabs ? Math.max(free.above, free.below) : 0, ...[...block.takes].map((lane) => suppliedFrom.get(lane) ?? 0));
    const isShorterAbove = Math.max(free.above, earliest) < Math.max(free.below, earliest);
    const side = busSide === 'RIGHT' || (busSide === 'BOTH' && isShorterAbove) ? 'above' : 'below';
    const x = Math.max(free[side], earliest);
    place(nodes, x, side === 'above' ? -BUS_TO_BLOCKS - height : bus.height + BUS_TO_BLOCKS);
    free[side] = x + width + BLOCK_GAP;
    block.feeds.forEach((lane) => suppliedFrom.set(lane, Math.max(suppliedFrom.get(lane) ?? 0, free[side])));
  }
  return { ...layout, nodes: layout.nodes.map((node) => ({ ...node, ...pick(placed.get(node.id) ?? node) })) };
}

const pick = ({ x, y }: { x: number; y: number }) => ({ x, y });
