import { describe, expect, it } from 'vitest';
import type { Bottleneck, CalculationResult, ItemBalance } from '../../types/calculation';
import { issuesOf } from './issues';

const bottleneck = (type: Bottleneck['type'], elementId: string, load: number): Bottleneck => ({
  type,
  elementId,
  load,
  severity: 'WARNING',
  message: '',
});
const item = (itemId: string, surplus: number) => ({ itemId, surplus }) as ItemBalance;
const result = (part: Partial<CalculationResult>) =>
  ({ bottlenecks: [], items: [], cycles: [], ...part }) as unknown as CalculationResult;

describe('issuesOf', () => {
  it('has nothing to say about a plan without problems', () => {
    expect(issuesOf(result({ items: [item('coal', 0)] }))).toEqual([]);
  });

  it('gives one entry per advice, the most serious first and the most loaded element on top', () => {
    const issues = issuesOf(
      result({
        bottlenecks: [
          bottleneck('MACHINE', 'pipe', 1),
          bottleneck('BELT', 'coal', 2.1),
          bottleneck('BELT', 'iron-ore', 6.8),
          bottleneck('INSERTER', 'bioflux', 1.2),
        ],
        items: [item('stone', 3)],
      }),
    );
    expect(issues.map(({ kind }) => kind)).toEqual(['INSERTERS', 'SURPLUS', 'BELTS', 'NO_RESERVE']);
    expect(issues[2]?.elements.map(({ id }) => id)).toEqual(['iron-ore', 'coal']);
  });

  it('separates loops that need a start from loops that need a delivery', () => {
    const cycles = [
      { recipeIds: [], itemIds: ['uranium-235'], sustainable: true },
      { recipeIds: [], itemIds: ['a', 'b'], sustainable: false, importedItem: 'a' },
    ];
    expect(issuesOf(result({ cycles })).map(({ kind, elements }) => [kind, elements[0]?.id])).toEqual([
      ['LOOP_BROKEN', 'a'],
      ['LOOP_START', 'uranium-235'],
    ]);
  });
});
