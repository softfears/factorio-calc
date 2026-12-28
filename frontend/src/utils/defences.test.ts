import { describe, expect, it } from 'vitest';
import type { Defence, Planet } from '../types/gameData';
import { defenceOf, defencesFor, hasDemolishers } from './defences';
import { GameIndex } from './gameIndex';
import { emptyPlan } from './plan';
import { dataset } from './testData';

const wall: Defence = { id: 'stone-wall', name: 'Wall', kind: 'WALL' };
const planet = (id: string, enemies?: Planet['enemies']) => ({ ...(dataset.planets[0] as Planet), id, enemies });
const index = new GameIndex({ ...dataset, defences: [wall], planets: [planet('nauvis', 'NESTS'), planet('vulcanus', 'TERRITORIES'), planet('aquilo')] });
const plan = { ...emptyPlan('test'), defence: { buildingIds: ['stone-wall'], margin: 10 } };

describe('defences', () => {
  it('are offered where something attacks, and without a planet', () => {
    expect(defencesFor(plan, index)).toEqual([wall]);
    expect(defenceOf({ ...plan, planetId: 'nauvis' }, index)).toEqual(plan.defence);
    expect(defencesFor({ ...plan, planetId: 'aquilo' }, index)).toEqual([]);
    expect(defenceOf({ ...plan, planetId: 'aquilo' }, index)).toBeUndefined();
  });

  it('leave out buildings that the dataset does not have', () => {
    expect(defenceOf({ ...plan, defence: { buildingIds: ['tesla-turret', 'stone-wall'] } }, index)?.buildingIds).toEqual(['stone-wall']);
    expect(defenceOf({ ...plan, defence: { buildingIds: ['tesla-turret'] } }, index)).toBeUndefined();
    expect(defenceOf(emptyPlan('test'), index)).toBeUndefined();
  });

  it('do not stop demolishers', () => {
    expect(hasDemolishers({ ...plan, planetId: 'vulcanus' }, index)).toBe(true);
    expect(hasDemolishers({ ...plan, planetId: 'nauvis' }, index)).toBe(false);
  });
});
