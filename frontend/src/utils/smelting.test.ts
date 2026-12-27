import { describe, expect, it } from 'vitest';
import type { LayoutAnalysis } from '../types/layout';
import type { ProductionPlan } from '../types/plan';
import { keepEquipment } from './keepEquipment';
import { addNode, EMPTY_LAYOUT } from './layoutEdit';
import { emptyPlan } from './plan';
import { chosenMachine, equipAll, planWithoutModules, SMELTING } from './smelting';
import { index } from './testData';

const plan = emptyPlan('test');
const speed = { modules: [{ moduleId: 'speed-module', count: 2 }] };

describe('equipment of all furnaces', () => {
  it('starts from the usual furnace', () => {
    expect(chosenMachine(plan, index, SMELTING)?.id).toBe('stone-furnace');
  });

  it('reaches recipes that had equipment of their own and leaves other recipes alone', () => {
    const own: ProductionPlan = { ...plan, recipeSetups: { 'iron-plate': { modules: [] }, 'kovarex-enrichment-process': speed } };
    const equipped = equipAll(own, index, SMELTING, 'electric-furnace', speed);
    expect(chosenMachine(equipped, index, SMELTING)?.id).toBe('electric-furnace');
    expect(equipped.machineSetups).toEqual({ 'electric-furnace': speed });
    expect(equipped.recipeSetups).toEqual({ 'kovarex-enrichment-process': speed });
  });

  it('compares with empty furnaces only when there are modules', () => {
    const empty = equipAll(plan, index, SMELTING, 'electric-furnace', { qualityId: 'rare' });
    expect(planWithoutModules(empty, index)).toBeUndefined();
    const equipped = equipAll(plan, index, SMELTING, 'electric-furnace', { qualityId: 'rare', ...speed });
    expect(planWithoutModules(equipped, index)?.machineSetups).toEqual({ 'electric-furnace': { qualityId: 'rare', modules: [], beacons: [] } });
  });

  it('does not change furnaces that are already drawn', () => {
    const iron = addNode(EMPTY_LAYOUT, { type: 'MACHINES', recipeId: 'iron-plate', machineCount: 4, x: 0, y: 0 });
    const uranium = addNode(iron.layout, { type: 'MACHINES', recipeId: 'kovarex-enrichment-process', machineCount: 1, x: 0, y: 200 });
    const present = { machineId: 'stone-furnace', modules: [], beacons: [] };
    const analysis = { nodes: [{ id: iron.id, setup: present }, { id: uranium.id, setup: { machineId: 'centrifuge' } }] } as unknown as LayoutAnalysis;
    const after = equipAll(plan, index, SMELTING, 'electric-furnace', speed);
    const kept = keepEquipment(uranium.layout, analysis, plan, after, index);
    expect(kept.nodes.map(({ setup }) => setup)).toEqual([present, undefined]);
    expect(keepEquipment(uranium.layout, analysis, plan, plan, index)).toEqual(uranium.layout);
  });
});
