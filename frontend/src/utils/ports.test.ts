import { describe, expect, it } from 'vitest';
import { emptyPlan } from './plan';
import { isRealDependency, portsOf } from './ports';
import { index } from './testData';

const plan = emptyPlan('test');
const machines = (recipeId: string) => ({ id: 'n', type: 'MACHINES' as const, recipeId, x: 0, y: 0 });

describe('portsOf', () => {
  it('adds the fuel of a burner machine', () => {
    expect(portsOf(machines('iron-plate'), [], index, plan, 'stone-furnace').inputs).toEqual(['iron-ore', 'coal']);
    expect(portsOf(machines('iron-plate'), [], index, plan, 'electric-furnace').inputs).toEqual(['iron-ore']);
    expect(portsOf(machines('iron-plate'), [], index, { ...plan, includeFuel: false }, 'stone-furnace').inputs).toEqual([
      'iron-ore',
    ]);
  });

  it('counts only the net result of recipes that return part of their ingredients', () => {
    expect(portsOf(machines('kovarex-enrichment-process'), [], index, plan)).toEqual({
      inputs: ['uranium-238'],
      outputs: ['uranium-235'],
    });
  });

  it('keeps connectors of existing connections', () => {
    const edge = { id: 'e', source: 'x', target: 'n', itemId: 'coal', lines: 1 };
    expect(portsOf(machines('iron-plate'), [edge], index, plan).inputs).toContain('coal');
  });
});

describe('isRealDependency', () => {
  const ends = { source: 'a', target: 'b', sourceHandle: 'iron-plate', targetHandle: 'iron-plate' };

  it('joins only connectors of the same item in different elements', () => {
    expect(isRealDependency(ends)).toBe(true);
    expect(isRealDependency({ ...ends, targetHandle: 'coal' })).toBe(false);
    expect(isRealDependency({ ...ends, target: 'a' })).toBe(false);
    expect(isRealDependency({ ...ends, sourceHandle: null, targetHandle: null })).toBe(false);
  });
});
