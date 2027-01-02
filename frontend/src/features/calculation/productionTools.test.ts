import { describe, expect, it } from 'vitest';
import type { Bottleneck } from '../../types/calculation';
import { GameIndex } from '../../utils/gameIndex';
import { emptyPlan } from '../../utils/plan';
import { dataset } from '../../utils/testData';
import { improved, qualityRates, recycle, rocketTargets, upgrade } from './productionTools';

const tiers = [0, 1, 2, 3, 5].map(level => ({ level, id: String(level), name: String(level), multiplier: 1, color: '' }));
const belt: Bottleneck = { type: 'BELT', severity: 'WARNING', elementId: 'iron-plate', load: 1.8, message: '' };
const arm: Bottleneck = { ...belt, type: 'INSERTER', severity: 'CRITICAL' };
const index = new GameIndex({
  ...dataset,
  belts: [15, 30, 45].map(itemsPerSecond => ({ id: String(itemsPerSecond), name: '', itemsPerSecond })),
  inserters: ['inserter', 'fast-inserter', 'bulk-inserter'].map((id, i) => ({ id, name: id, cycleTicks: 30 - i * 5, bulk: i === 2 })),
  inserterCapacityLevels: [{ level: 0, hand: 1, bulkHand: 3 }],
});

describe('production tools', () => {
  it('conserves output and rolls once between epic and legendary', () => {
    const rates = qualityRates(tiers, '0', 0.2, 10000);
    expect(rates.reduce((sum, r) => sum + r.amount, 0)).toBeCloseTo(10000);
    expect(rates.at(-1)?.amount).toBeCloseTo(2);
    expect(qualityRates(tiers, '3', 0.2, 100).map(r => r.amount)).toEqual([80, 20]);
    expect(qualityRates(tiers, '5', 1, 100)[0]?.amount).toBe(100);
  });

  it('does not discount the expected scrap yield twice', () => {
    expect(recycle({
      id: 'scrap-recycling', kind: 'RECYCLING', name: '', categories: ['recycling'], seconds: 0.2,
      ingredients: [{ item: 'scrap', amount: 1 }], products: [{ item: 'ice', amount: 0.05, probability: 0.05 }],
    }, 200, 0.5)).toEqual({ machines: 2, outputs: [{ item: 'ice', amount: 10 }] });
  });

  it('updates just the rocket part target', () => {
    const plan = emptyPlan(dataset.id);
    plan.targets = [{ itemId: 'gear', amount: 1, unit: 'PER_SECOND', stock: 10 }];
    plan.targets = rocketTargets(plan, 1);
    expect(rocketTargets(plan, 2)).toEqual([plan.targets[0], { itemId: 'rocket-part', amount: 100, unit: 'PER_MINUTE' }]);
    expect(plan.targets[1]?.amount).toBe(50);
  });

  it('chooses a sufficient belt and respects the inserter ceiling and existing logistics', () => {
    const plan = emptyPlan(dataset.id);
    plan.logistics = { bestInserterId: 'fast-inserter', beltStackSize: 2 };
    expect(upgrade(plan, index, [belt, arm])).toEqual({ ...plan.logistics, beltId: '30', inserterId: 'fast-inserter' });
    expect(upgrade(plan, index, [])).toBeUndefined();
    plan.logistics.bestInserterId = 'inserter';
    expect(upgrade(plan, index, [arm])).toBeUndefined();
  });

  it('rejects equal results, tradeoffs and new critical issues', () => {
    expect(improved([belt, arm], [belt])).toBe(true);
    expect(improved([belt], [belt])).toBe(false);
    expect(improved([arm], [belt])).toBe(false);
    expect(improved([belt], [{ ...arm, type: 'SUPPLY' }])).toBe(false);
  });
});
