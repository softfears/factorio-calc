import type { GuideLayout, InserterPart, MachinePart } from './guideLayout';

/** All of them were built in Factorio and measured: docs/poradnik.md. */

const ASSEMBLER = 'assembling-machine-1';
const FAST = 'fast-inserter';
const LONG = 'long-handed-inserter';
const NORMAL = 'inserter';
const range = (count: number) => Array.from({ length: count }, (_, at) => at);

const FURNACES = 24;
const furnaceLine: GuideLayout = {
  id: 'furnaceLine',
  name: '48 pieców na pełną żółtą taśmę',
  belts: range(11).map((y) => (y % 5 === 0 ? '>' : '.').repeat(FURNACES * 2)),
  machines: range(FURNACES).flatMap((at): MachinePart[] => [
    { at: [at * 2, 2], machineId: 'stone-furnace', size: 2 },
    { at: [at * 2, 7], machineId: 'stone-furnace', size: 2 },
  ]),
  inserters: range(FURNACES).flatMap((at): InserterPart[] => [
    { at: [at * 2, 1], inserterId: NORMAL, towards: 's' },
    { at: [at * 2, 4], inserterId: NORMAL, towards: 's' },
    { at: [at * 2, 6], inserterId: NORMAL, towards: 'n' },
    { at: [at * 2, 9], inserterId: NORMAL, towards: 'n' },
  ]),
  poles: range(FURNACES / 2).flatMap((at): [number, number][] => [1, 4, 9].map((y) => [at * 4 + 1, y])),
  items: [
    ...[0, 10].flatMap((y): GuideLayout['items'] & object => [
      { at: [1, y], itemId: 'iron-ore', lane: 'left' },
      { at: [1, y], itemId: 'coal', lane: 'right' },
    ]),
    { at: [46, 5], itemId: 'iron-plate' },
  ],
};

const circuits: GuideLayout = {
  id: 'circuits',
  name: 'Zielone układy: 3 maszyny kabli na 2 układów',
  belts: ['>>>>>>>>>', ...range(9).map(() => '.........'), '>>>>>>>>>', '>>>>>>>>>'],
  machines: [
    ...[0, 3, 6].map((x): MachinePart => ({ at: [x, 2], machineId: ASSEMBLER, size: 3, recipeId: 'copper-cable' })),
    ...[1, 5].map((x): MachinePart => ({ at: [x, 6], machineId: ASSEMBLER, size: 3, recipeId: 'electronic-circuit' })),
  ],
  inserters: [
    ...[1, 4, 7].map((x): InserterPart => ({ at: [x, 1], inserterId: FAST, towards: 's' })),
    ...[1, 2, 3, 5, 6, 7].map((x): InserterPart => ({ at: [x, 5], inserterId: FAST, towards: 's' })),
    ...[1, 5].map((x): InserterPart => ({ at: [x, 9], inserterId: FAST, towards: 'n' })),
    ...[3, 7].map((x): InserterPart => ({ at: [x, 9], inserterId: LONG, towards: 's' })),
  ],
  poles: [[2, 1], [6, 1], [0, 5], [4, 5], [8, 5], [2, 9], [6, 9]],
  items: [
    { at: [0, 0], itemId: 'copper-plate' },
    { at: [0, 10], itemId: 'iron-plate' },
    { at: [8, 11], itemId: 'electronic-circuit' },
  ],
};

const PACK_COLUMNS = range(5).map((at) => 6 + at * 3);
const redScience: GuideLayout = {
  id: 'redScience',
  name: 'Czerwona nauka: dwie linie, wspólne taśmy',
  belts: [
    '>>>>.v...............',
    ...range(5).map(() => '.....v...............'),
    '..>>>>>>>>>>>>>>>>>>>',
    '......>>>>>>>>>>>>>>>',
  ],
  machines: [
    { at: [1, 2], machineId: ASSEMBLER, size: 3, recipeId: 'iron-gear-wheel' },
    ...PACK_COLUMNS.flatMap((x): MachinePart[] =>
      [2, 9].map((y) => ({ at: [x, y], machineId: ASSEMBLER, size: 3, recipeId: 'automation-science-pack' })),
    ),
  ],
  inserters: [
    { at: [1, 1], inserterId: FAST, towards: 's' },
    { at: [3, 1], inserterId: FAST, towards: 's' },
    { at: [2, 5], inserterId: FAST, towards: 's' },
    ...PACK_COLUMNS.flatMap((x): InserterPart[] => [
      { at: [x, 5], inserterId: NORMAL, towards: 'n' },
      { at: [x + 2, 5], inserterId: LONG, towards: 's' },
      { at: [x, 8], inserterId: LONG, towards: 's' },
      { at: [x + 2, 8], inserterId: NORMAL, towards: 'n' },
    ]),
  ],
  poles: [[2, 1], [3, 5], ...PACK_COLUMNS.flatMap((x): [number, number][] => [[x + 1, 5], [x + 1, 8]])],
  items: [
    { at: [0, 0], itemId: 'iron-plate' },
    { at: [5, 1], itemId: 'copper-plate' },
    { at: [7, 6], itemId: 'copper-plate', lane: 'left' },
    { at: [7, 6], itemId: 'iron-gear-wheel', lane: 'right' },
    { at: [20, 7], itemId: 'automation-science-pack' },
  ],
};

export const PRODUCTION_LAYOUTS = { furnaceLine, circuits, redScience } satisfies Record<string, GuideLayout>;
