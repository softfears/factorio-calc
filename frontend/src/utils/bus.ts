import type { FactoryStyle } from '../types/blueprint';
import type { FactoryLayout, LayoutEdge, LayoutNode } from '../types/layout';
import type { BusDirection, BusSide, Compactness, LaboratoryPlace, LaboratorySide, LogisticsSettings, PackBlockStyle, ProductionPlan, Smelting } from '../types/plan';
import { factoriesOf } from './factories';
import { centreSide, runsBackwards } from './smeltingGroup';

/** Geometry of a main bus on the canvas. */

const BELT_HEIGHT = 12;
const DRAWN_BELTS = 12;
const SMALLEST_LANE = 30;
const SMALLEST_LENGTH = 400;
const END_MARGIN = 120;

export const isBus = (node: LayoutNode | undefined): boolean => node?.type === 'BUS';

/** A factory is built the way it was drawn, unless the player decides otherwise. The drawing of a city shows only its machines. */
export const styleOf = (layout: FactoryLayout, { cityBlocks }: LogisticsSettings): FactoryStyle =>
  layout.nodes.some(isBus) ? 'MAIN_BUS' : cityBlocks ? 'CITY_BLOCKS' : 'COMPACT';

export const busSideOf = (side: BusSide | undefined): BusSide => side ?? 'BOTH';

export const busDirectionOf = (direction: BusDirection | undefined): BusDirection => direction ?? 'VERTICAL';

/** As on the slider. */
export const COMPACTNESS_NAMES: Record<Compactness, string> = { LOOSE: 'Luźny', NORMAL: 'Zwykły', TIGHT: 'Ciasny', TIGHTEST: 'Najciaśniejszy' };

export const compactnessOf = (compactness: Compactness | undefined): Compactness => compactness ?? 'TIGHT';

export const packBlockStyleOf = (style: PackBlockStyle | undefined): PackBlockStyle => style ?? 'PUZZLE';

/** Whether an item is a science pack, or research that needs some. */
export const needsPacks = (itemId: string): boolean => /-science-pack$|^research:|^laboratories:/.test(itemId);

type Placed = Pick<ProductionPlan, 'logistics' | 'laboratoryPlace' | 'smelting'>;

/** Side of the map where the finished products leave. @param direction of the main bus; `undefined` for a compact factory */
const endOf = (smelting: Smelting | undefined, direction: BusDirection | undefined): LaboratorySide =>
  direction === 'HORIZONTAL' ? (runsBackwards(smelting, direction) ? 'LEFT' : 'RIGHT') : runsBackwards(smelting, direction) ? 'TOP' : 'BOTTOM';

/** Laboratories at the end of the factory stay there when it turns. */
function withLaboratoriesAtEnd(place: LaboratoryPlace | undefined, before: LaboratorySide, after: LaboratorySide): LaboratoryPlace | undefined {
  return before !== after && place?.x === undefined && (place?.side ?? 'BOTTOM') === before ? { side: after } : place;
}

export function turnBus<P extends Placed>(plan: P, busDirection: BusDirection): P {
  const before = busDirectionOf(plan.logistics.busDirection);
  // What older projects call the left side depends on the direction, but the furnaces should stay where the player sees them.
  const smelting = centreSide(plan.smelting, before) ?? plan.smelting;
  const laboratoryPlace = withLaboratoriesAtEnd(plan.laboratoryPlace, endOf(smelting, before), endOf(smelting, busDirection));
  return { ...plan, smelting, logistics: { ...plan.logistics, busDirection }, laboratoryPlace };
}

/** @param direction of the main bus; `undefined` for a compact factory */
export function moveFurnaces<P extends Placed>(plan: P, smelting: Smelting, direction: BusDirection | undefined): P {
  return { ...plan, smelting, laboratoryPlace: withLaboratoriesAtEnd(plan.laboratoryPlace, endOf(plan.smelting, direction), endOf(smelting, direction)) };
}

/** These choices only decide where blocks and furnaces stand and what moves items between them, so changing them must not start new calculations. */
export const withoutBusChoices = (plan: ProductionPlan): ProductionPlan => ({
  ...plan,
  smelting: undefined,
  logistics: { ...plan.logistics, busSide: undefined, busDirection: undefined, compactness: undefined, packBlockStyle: undefined, cityBlocks: undefined, cityBlockSize: undefined, bestInserterId: undefined },
});

/** One stripe for every belt, up to a readable limit. */
export const drawnBelts = (lines = 1) => Math.min(lines, DRAWN_BELTS);

export const laneHeight = (lines?: number) => Math.max(SMALLEST_LANE, drawnBelts(lines) * BELT_HEIGHT + 6);

interface Branch {
  edge: LayoutEdge;
  lane: LayoutNode;
  block: LayoutNode;
  /** `in` leads from the lane to the block, `out` back to the lane. */
  side: 'in' | 'out';
}

/** Connections with a lane at exactly one end. */
function branches(layout: FactoryLayout): Branch[] {
  const nodes = new Map(layout.nodes.map((node) => [node.id, node]));
  return layout.edges.flatMap((edge): Branch[] => {
    const source = nodes.get(edge.source);
    const target = nodes.get(edge.target);
    if (!source || !target || isBus(source) === isBus(target)) return [];
    return isBus(source)
      ? [{ edge, lane: source, block: target, side: 'in' }]
      : [{ edge, lane: target, block: source, side: 'out' }];
  });
}

/** Lengths by lane. All lanes of one factory end together, behind the last block that uses its bus. */
export function laneLengths(layout: FactoryLayout, nodeWidth: number): Map<string, number> {
  const lanes = layout.nodes.filter(isBus);
  if (lanes.length === 0) return new Map();
  const factories = factoriesOf(layout);
  const ends = new Map<string | undefined, number>();
  for (const { lane, block } of branches(layout)) {
    const factory = factories.get(lane.id);
    ends.set(factory, Math.max(ends.get(factory) ?? 0, block.x + nodeWidth));
  }
  return new Map(lanes.map(({ id, x }) => [id, Math.max(SMALLEST_LENGTH, (ends.get(factories.get(id)) ?? 0) + END_MARGIN - x)]));
}

/**
 * Gives branches that run up or down beside the same column of blocks their own tracks, so that lines of different
 * items never lie on top of each other. Branches of one lane share a track.
 */
export function branchTracks(layout: FactoryLayout): Map<LayoutEdge['id'], number> {
  const columns = new Map<string, string[]>();
  const tracks = new Map<string, number>();
  for (const { edge, lane, block, side } of branches(layout)) {
    const key = `${side}/${block.y > lane.y}/${Math.round(block.x / 10)}`;
    const lanes = columns.get(key) ?? [];
    if (!lanes.includes(lane.id)) lanes.push(lane.id);
    columns.set(key, lanes);
    tracks.set(edge.id, lanes.indexOf(lane.id));
  }
  return tracks;
}

const TRACK_GAP = 11;
const FIRST_TRACK = 26;
const CORNER = 6;

export interface BranchInput {
  side: Branch['side'];
  /** Connector of the block. */
  blockX: number;
  blockY: number;
  laneY: number;
  /** Where the lane begins. Blocks to the left of it feed its end instead. */
  laneX: number;
  track: number;
}

/** Path between a lane and a block: straight up or down from the lane, then sideways to the connector. */
export function branchPath(input: BranchInput): { path: string; x: number } | undefined {
  const { side, blockX, blockY, laneY, laneX, track } = input;
  const away = side === 'in' ? -1 : 1;
  const x = blockX + away * (FIRST_TRACK + track * TRACK_GAP);
  if (x < laneX) return undefined;
  const vertical = Math.sign(blockY - laneY) || 1;
  const corner = Math.min(CORNER, Math.abs(blockY - laneY));
  const path =
    side === 'in'
      ? `M ${x} ${laneY} V ${blockY - vertical * corner} Q ${x} ${blockY} ${x + corner} ${blockY} H ${blockX}`
      : `M ${blockX} ${blockY} H ${x - corner} Q ${x} ${blockY} ${x} ${blockY - vertical * corner} V ${laneY}`;
  return { path, x };
}
