import type { FactoryLayout, LayoutEdge, LayoutNode } from '../types/layout';

/** Geometry of a main bus on the canvas. */

const BELT_HEIGHT = 12;
const DRAWN_BELTS = 12;
const SMALLEST_LANE = 30;
const SMALLEST_LENGTH = 400;
const END_MARGIN = 120;

export const isBus = (node: LayoutNode | undefined): boolean => node?.type === 'BUS';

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

/** All lanes end together, behind the last block that uses the bus. */
export function busEnd(layout: FactoryLayout, nodeWidth: number): number {
  return Math.max(0, ...branches(layout).map(({ block }) => block.x + nodeWidth)) + END_MARGIN;
}

export const laneLength = (lane: LayoutNode, end: number) => Math.max(SMALLEST_LENGTH, end - lane.x);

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
