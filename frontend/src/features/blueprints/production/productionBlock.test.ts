import { inflateSync } from 'node:zlib';
import { describe, expect, it } from 'vitest';
import { GameIndex } from '../../../utils/gameIndex';
import { dataset } from '../../../utils/testData';
import type { Machine, Recipe } from '../../../types/gameData';
import { productionBlock, productionText } from './productionBlock';

const tiers = ['normal', 'uncommon', 'rare', 'epic', 'legendary'];
function example(machineId: string, recipeId: string, qualityChance = 0, count = 0) {
  const machine: Machine = {
    id: machineId, name: machineId, kind: 'CRAFTING', speed: 1, categories: [], size: [3, 3], energy: { type: 'ELECTRIC' },
  };
  const recipe: Recipe = {
    id: recipeId, name: recipeId, categories: [], kind: machineId === 'recycler' ? 'RECYCLING' : 'CRAFTING',
    ingredients: (machineId === 'rocket-silo' ? ['processing-unit', 'low-density-structure', 'rocket-fuel'] : ['input'])
      .map(item => ({ item, amount: 1 })),
    products: (machineId === 'recycler' ? ['iron-plate', 'copper-plate'] : [recipeId]).map(item => ({ item, amount: 1 })),
    seconds: 1,
  };
  const index = new GameIndex({
    ...dataset, variant: 'SPACE_AGE', gameVersion: '2.1.28', machines: [machine], recipes: [recipe],
    items: [...recipe.ingredients, ...recipe.products].map(({ item }) => ({ id: item, name: item, type: 'ITEM', group: '' })),
    qualities: tiers.map((id, level) => ({ id, name: id, level, multiplier: 1, color: '' })),
  });
  const result = productionBlock(index, {
    machineId, recipeId, qualityChance, setup: {
      beacons: count ? [{ beaconId: 'beacon', count, modules: [{ moduleId: 'efficiency-module', count: 2 }] }] : [],
    },
  });
  if (!result) throw new Error('Missing production block');
  return result;
}

describe('Space Age cell exports', () => {
  it('exports one filtered lane for each material and quality combination', async () => {
    const cell = example('recycler', 'scrap-recycling', 0.1);
    const text = await productionText(cell);
    const json = JSON.parse(inflateSync(Buffer.from(text.slice(1), 'base64')).toString());
    expect(json.blueprint).toEqual(cell.blueprint);
    expect(cell.blueprint.entities[0]).not.toHaveProperty('recipe');
    const filters = cell.blueprint.entities.filter(e => e.name === 'express-splitter').map(e => e.filter);
    expect(filters).toEqual(['iron-plate', 'copper-plate'].flatMap(name => tiers.map(quality => ({ name, quality, comparator: '=' }))));
  });

  it('limits the beacon ring and preserves the requested count', () => {
    const cell = example('assembling-machine-3', 'iron-gear-wheel', 0.1, 12);
    expect(cell.placed).toBe(8);
    expect(cell.wanted).toBe(12);
    expect(cell.blueprint.entities.filter(e => e.name === 'beacon')).toHaveLength(8);
    expect(cell.outputs.map(o => o.quality)).toEqual(tiers);
  });

  it('powers all loading arms and enables automatic platform requests', () => {
    const cell = example('rocket-silo', 'rocket-part', 0, 12);
    const { entities } = cell.blueprint;
    expect(entities[0]).toMatchObject({ name: 'rocket-silo', use_transitional_requests: true });
    const poles = entities.filter(e => e.name === 'medium-electric-pole');
    const arms = entities.filter(e => e.name === 'bulk-inserter');
    expect(arms).toHaveLength(3);
    expect(entities.filter(e => e.name === 'requester-chest')).toHaveLength(3);
    for (const arm of arms) {
      expect(poles.some(p => Math.max(Math.abs(p.position.x - arm.position.x), Math.abs(p.position.y - arm.position.y)) <= 3)).toBe(true);
    }
    expect(cell.outputs).toEqual([]);
  });
});
