import { describe, expect, it } from 'vitest';
import type { FactoryLayout, LayoutAnalysis, LayoutNode, NodeState } from '../types/layout';
import { buildList, missingIngredients, needsFitting, scopeBalance } from './estimate';
import { fragmentFromText, fragmentOf, fragmentToText } from './fragment';
import { addGroup, groupBox } from './groups';
import { addNode, insertFragment, removeElements } from './layoutEdit';
import { countEdit, isBuilt, setBuilt, setLocked, streamEdit } from './nodeEdits';
import { placeAdded } from './placement';
import { index } from './testData';

const sizeOf = () => ({ width: 200, height: 100 });

const plate: LayoutNode = { id: 'plate', type: 'MACHINES', recipeId: 'iron-plate', machineCount: 4, x: 400, y: 0 };
const layout: FactoryLayout = {
  nodes: [
    { id: 'ore', type: 'SOURCE', itemId: 'iron-ore', x: 0, y: 0 },
    plate,
    { id: 'more', type: 'MACHINES', recipeId: 'iron-plate', machineCount: 2, builtCount: 1, x: 400, y: 200 },
  ],
  edges: [{ id: 'e', source: 'ore', target: 'plate', itemId: 'iron-ore', lines: 1 }],
};

const state = (id: string, count: number): NodeState => ({
  id,
  status: 'OK',
  workingMachines: 0,
  utilization: 0,
  machineId: 'electric-furnace',
  speed: 2,
  productivity: 0,
  inputs: [],
  outputs: [],
  fullInputs: [{ itemId: 'iron-ore', perSecond: count * 0.5 }],
  fullOutputs: [{ itemId: 'iron-plate', perSecond: count * 0.5 }],
  averageElectricWatts: 0,
  accumulators: 0,
  setup: { modules: [{ moduleId: 'speed-module', count: 2 }] },
});

const analysis: LayoutAnalysis = {
  nodes: [state('plate', 4), state('more', 2)],
  edges: [],
  targets: [],
  bottlenecks: [],
  violations: [],
  averageElectricWatts: 0,
  peakElectricWatts: 0,
  inserterWatts: 0,
  generatedWatts: 0,
  accumulators: 0,
  machines: 6,
};

describe('values set by hand', () => {
  it('locks a typed number of machines', () => {
    expect(countEdit(7)).toEqual({ machineCount: 7, lock: {} });
  });

  it('places enough machines for a typed stream and keeps the exact stream', () => {
    expect(streamEdit(plate, state('plate', 4), 'iron-plate', 2.6)).toEqual({
      machineCount: 6,
      lock: { itemId: 'iron-plate', ratePerSecond: 2.6 },
    });
    expect(streamEdit(plate, state('plate', 4), 'iron-plate', 1.5)).toMatchObject({ machineCount: 3 });
  });

  it('locks only elements that have a value to keep', () => {
    const locked = setLocked(layout, new Set(['ore', 'plate']), true);
    expect(locked.nodes.map(({ lock }) => lock)).toEqual([undefined, {}, undefined]);
  });

  it('remembers how many machines stand, so later ones are still to be built', () => {
    const built = setBuilt(layout, new Set(['plate']), true).nodes[1];
    expect(built?.builtCount).toBe(4);
    expect(isBuilt({ ...plate, builtCount: 4 })).toBe(true);
    expect(isBuilt({ ...plate, builtCount: 4, machineCount: 9 })).toBe(false);
  });
});

describe('copied fragments', () => {
  it('survive the clipboard and leave out connections to the rest', () => {
    const copied = fragmentFromText(fragmentToText(fragmentOf(layout, new Set(['plate', 'more'])), 'test'));
    expect(copied?.datasetId).toBe('test');
    expect(copied?.fragment).toMatchObject({ nodes: [{ id: 'n1', machineCount: 4 }, { id: 'n2' }], edges: [] });
  });

  it('keep a group that is copied whole', () => {
    const grouped = addGroup(layout, ['ore', 'plate'], 'Huta').layout;
    const { layout: pasted } = insertFragment(grouped, fragmentOf(grouped, new Set(['ore', 'plate'])), { x: 0, y: 600 }, { joinBus: false, sizeOf });
    expect(pasted.groups?.map(({ name }) => name)).toEqual(['Huta', 'Huta']);
    expect(pasted.groups?.[1]?.nodeIds.every((id) => pasted.nodes.some((node) => node.id === id))).toBe(true);
    expect(pasted.edges).toHaveLength(2);
  });

  it('are told apart from other text', () => {
    expect(fragmentFromText('0eNqVkd1qwzAMhV')).toBeUndefined();
    expect(fragmentFromText('{"format":"factory-planner/fragment-1","nodes":[{}],"edges":[]}')).toBeUndefined();
  });
});

describe('groups', () => {
  it('frame their elements and lose removed ones', () => {
    const { layout: grouped, id } = addGroup(layout, ['plate', 'more'], 'Huta');
    const boxOf = (nodeId: string) => {
      const node = grouped.nodes.find((candidate) => candidate.id === nodeId);
      return node && { x: node.x, y: node.y, ...sizeOf() };
    };
    expect(groupBox({ id, name: 'Huta', nodeIds: ['plate', 'more'] }, boxOf)).toEqual({ x: 380, y: -60, width: 240, height: 380 });
    expect(removeElements(grouped, ['plate'], []).groups?.[0]?.nodeIds).toEqual(['more']);
    expect(removeElements(grouped, [id], [])).toMatchObject({ groups: [], nodes: layout.nodes });
  });

  it('take elements over from another group', () => {
    const first = addGroup(layout, ['ore', 'plate'], 'A').layout;
    expect(addGroup(first, ['plate', 'more'], 'B').layout.groups?.map(({ nodeIds }) => nodeIds)).toEqual([['ore'], ['plate', 'more']]);
  });
});

describe('placing added elements', () => {
  it('puts them left of what they supply and moves nothing else', () => {
    const placed = placeAdded(layout, ['ore'], sizeOf);
    expect(placed.nodes[0]?.x).toBeLessThanOrEqual(40);
    expect(placed.nodes.slice(1)).toEqual(layout.nodes.slice(1));
  });
});

describe('placing a new chain', () => {
  it('ends at the chosen point and moves below a group it would cover', () => {
    const drawn = { ...layout, nodes: layout.nodes.map((node) => ({ ...node, x: 0, y: 0 })) };
    const grouped = addGroup(drawn, drawn.nodes.map(({ id }) => id), 'Grupa').layout;
    const added = addNode(grouped, { type: 'SINK', itemId: 'iron-plate', x: 0, y: 0 });
    const placed = placeAdded(added.layout, [added.id], sizeOf, { x: 200, y: 50 });
    const target = placed.nodes.find(({ id }) => id === added.id);
    expect(target?.x).toBe(0);
    expect(target?.y).toBeGreaterThanOrEqual(120);
  });
});

describe('estimate', () => {
  it('counts machines and modules, and what already stands', () => {
    const list = buildList(layout, analysis, index);
    expect(list.machines).toEqual([{ id: 'electric-furnace', needed: 6, built: 1 }]);
    expect(list.modules).toEqual([{ id: 'speed-module', needed: 12, built: 2 }]);
    expect(buildList(layout, analysis, index, new Set(['plate'])).machines[0]?.needed).toBe(4);
    expect(missingIngredients(list, index)).toEqual([]);
  });

  it('separates products from what has to be brought in', () => {
    expect(scopeBalance(layout, analysis)).toEqual({
      products: [{ itemId: 'iron-plate', perSecond: 3 }],
      external: [{ itemId: 'iron-ore', perSecond: 3 }],
      shortages: [],
    });
  });

  it('count a drawn delivery before calling anything too little', () => {
    const user = { ...state('gear', 1), fullInputs: [{ itemId: 'iron-plate', perSecond: 5 }], fullOutputs: [] };
    const nodes: LayoutNode[] = [plate, { id: 'gear', type: 'MACHINES', recipeId: 'gear', machineCount: 1, x: 0, y: 0 }];
    const balance = (ratePerSecond?: number) =>
      scopeBalance(
        { nodes: [...nodes, { id: 's', type: 'SOURCE', itemId: 'iron-plate', ratePerSecond, x: 0, y: 0 }], edges: [] },
        { ...analysis, nodes: [state('plate', 4), user] },
      );
    expect(balance().shortages).toEqual([]);
    expect(balance().external).toContainEqual({ itemId: 'iron-plate', perSecond: 3 });
    expect(balance(1).shortages).toEqual([{ itemId: 'iron-plate', perSecond: 2 }]);
  });

  it('does not ask for more than four times what a barely used machine needs once the targets are reached', () => {
    const user = { ...state('gear', 1), utilization: 0.04, fullInputs: [{ itemId: 'iron-plate', perSecond: 10 }], fullOutputs: [] };
    const nodes: LayoutNode[] = [plate, { id: 'gear', type: 'MACHINES', recipeId: 'gear', machineCount: 1, x: 0, y: 0 }];
    const shortages = (delivered: number) =>
      scopeBalance(
        { nodes, edges: [] },
        { ...analysis, nodes: [state('plate', 4), user], targets: [{ nodeId: 't', itemId: 'gear', demanded: 1, delivered }] },
      ).shortages;
    expect(shortages(1)).toEqual([]);
    expect(shortages(0.5)).toHaveLength(1);
  });

  it('offers fitting for a missed target or a shortage without targets, not for a small reserve', () => {
    const user = { ...state('gear', 1), utilization: 1, fullInputs: [{ itemId: 'iron-plate', perSecond: 10 }], fullOutputs: [] };
    const nodes: LayoutNode[] = [plate, { id: 'gear', type: 'MACHINES', recipeId: 'gear', machineCount: 1, x: 0, y: 0 }];
    const isNeeded = (targets: LayoutAnalysis['targets'], states = [state('plate', 4), user]) =>
      needsFitting({ nodes, edges: [] }, { ...analysis, nodes: states, targets });
    const target = { nodeId: 't', itemId: 'gear', demanded: 1 };
    expect(isNeeded([{ ...target, delivered: 0.5 }])).toBe(true);
    expect(isNeeded([{ ...target, delivered: 1 }])).toBe(false);
    expect(isNeeded([])).toBe(true);
    expect(isNeeded([], [state('plate', 4)])).toBe(false);
  });
});
