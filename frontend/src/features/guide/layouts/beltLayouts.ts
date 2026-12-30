import type { GuideLayout, SplitterPart } from './guideLayout';

/** All of them were built in Factorio and measured: docs/poradnik.md. */

const IRON = 'iron-plate';
const COPPER = 'copper-plate';

/** Four belts in, four out. The last two splitters let any two inputs fill any two outputs. */
const FOUR = ['....', 'v..v', 'vssv', '>vv<', '....', 'v<>v', 'vSSv', '....'];
/** Below one row of ordinary belts. */
const fourSplitters = (x: number): SplitterPart[] =>
  ([[0, 1], [2, 1], [1, 2], [1, 5], [0, 8], [2, 8]] as const).map(([dx, y]) => ({ at: [x + dx, y], heading: 's' }));

/** Brings every belt of the left four next to one of the right four. */
const SHUFFLE = ['vvsvvvss', 'v>esvsEv', 'sv<<<v<<', '.sS.v<S.', '.v<.s.sS', 'v<vW..w<', '>evS.SEv', 'SSvvSvSv'];

export const BELT_LAYOUTS = {
  twoItems: {
    id: 'twoItems',
    name: 'Dwa przedmioty na jednej taśmie',
    belts: ['>>>v<<<', '...v...', '...v...', '...v...'],
    items: [
      { at: [1, 0], itemId: IRON },
      { at: [5, 0], itemId: COPPER },
      { at: [3, 2], itemId: IRON, lane: 'right' },
      { at: [3, 2], itemId: COPPER, lane: 'left' },
    ],
  },
  crossing: {
    id: 'crossing',
    name: 'Przejście pod czterema taśmami',
    belts: ['..vvvv..', '>evvvvE>', '..vvvv..'],
    items: [
      { at: [0, 1], itemId: IRON },
      { at: [7, 1], itemId: IRON },
      { at: [3, 0], itemId: COPPER },
      { at: [4, 2], itemId: COPPER },
    ],
  },
  oneLane: {
    id: 'oneLane',
    name: 'Odcięcie jednego pasa',
    belts: ['v.....', 'v.....', 'e..E>>'],
    items: [
      { at: [0, 0], itemId: IRON, lane: 'left' },
      { at: [0, 0], itemId: COPPER, lane: 'right' },
    ],
  },
  laneBalancer: {
    id: 'laneBalancer',
    name: 'Wyrównanie pasów jednej taśmy',
    belts: ['>.>>v..', '..v.>>>', '..>>^..'],
    splitters: [{ at: [1, 0], heading: 'e' }],
    items: [
      { at: [0, 0], itemId: IRON, lane: 'left' },
      { at: [6, 1], itemId: IRON },
    ],
  },
  overflow: {
    id: 'overflow',
    name: 'Najpierw ważniejszy odbiorca',
    belts: ['>>.>>>', '...>>>'],
    splitters: [{ at: [2, 0], heading: 'e', outputPriority: 'left' }],
    items: [
      { at: [0, 0], itemId: IRON },
      { at: [4, 0], itemId: IRON },
    ],
  },
  inputFirst: {
    id: 'inputFirst',
    name: 'Najpierw jedno źródło, potem drugie',
    belts: ['>>.>>>', '>>....'],
    splitters: [{ at: [2, 0], heading: 'e', inputPriority: 'left' }],
    items: [
      { at: [0, 0], itemId: IRON },
      { at: [0, 1], itemId: IRON },
      { at: [4, 0], itemId: IRON },
    ],
  },
  sorting: {
    id: 'sorting',
    name: 'Sortowanie filtrem',
    belts: ['>>.>>>', '...>>>'],
    splitters: [{ at: [2, 0], heading: 'e', outputPriority: 'right', filter: COPPER }],
    items: [
      { at: [0, 0], itemId: IRON, lane: 'left' },
      { at: [0, 0], itemId: COPPER, lane: 'right' },
      { at: [4, 0], itemId: IRON },
      { at: [4, 1], itemId: COPPER },
    ],
  },
  busBranch: {
    id: 'busBranch',
    name: 'Odejście z main busa',
    belts: [
      'vvvv..vvvv..',
      'vvv...vvvv..',
      'vvvv>evvvvE>',
      'vv....vvvv..',
      'v..v..vvvv..',
      '..vv..vvvv..',
      'vvvv..vvvv..',
    ],
    splitters: [
      { at: [3, 1], heading: 's', outputPriority: 'left' },
      { at: [2, 3], heading: 's', outputPriority: 'left' },
      { at: [1, 4], heading: 's', outputPriority: 'left' },
      { at: [0, 5], heading: 's', outputPriority: 'left' },
    ],
    items: [
      { at: [1, 0], itemId: IRON },
      { at: [3, 0], itemId: IRON },
      { at: [7, 0], itemId: COPPER },
      { at: [9, 0], itemId: COPPER },
      { at: [11, 2], itemId: IRON },
    ],
  },
  balancer2: { id: 'balancer2', name: 'Balanser 2 na 2', belts: ['vv', '..', 'vv'], splitters: [{ at: [0, 1], heading: 's' }] },
  balancer3: {
    id: 'balancer3',
    name: 'Balanser 3 na 3',
    belts: ['vvvv<', ...FOUR.map((row) => `${row}^`), 'vvv>^'],
    splitters: fourSplitters(0),
  },
  balancer4: { id: 'balancer4', name: 'Balanser 4 na 4', belts: ['vvvv', ...FOUR, 'vvvv'], splitters: fourSplitters(0) },
  balancer8: {
    id: 'balancer8',
    name: 'Balanser 8 na 8',
    belts: ['v'.repeat(8), ...FOUR.map((row) => row + row), ...SHUFFLE, '.'.repeat(8), 'v'.repeat(8)],
    splitters: [...fourSplitters(0), ...fourSplitters(4), ...[0, 2, 4, 6].map((x): SplitterPart => ({ at: [x, 17], heading: 's' }))],
  },
} satisfies Record<string, GuideLayout>;
