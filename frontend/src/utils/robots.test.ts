import { describe, expect, it } from 'vitest';
import { GameIndex } from './gameIndex';
import { emptyPlan } from './plan';
import { carryItems, hasRobots, robotsOf } from './robots';
import { dataset } from './testData';

const roboport = { id: 'roboport', size: 4, logisticDistance: 25, constructionDistance: 55, idleWatts: 50_000, maximumWatts: 5_000_000, robotCapacity: 350, storeId: 'storage-chest' };
const platforms = dataset.planets.slice(0, 1).map((planet) => ({ ...planet, id: 'platform', surface: 'space-platform' }));
const index = new GameIndex({ ...dataset, roboport, planets: [...dataset.planets, ...platforms] });
const plan = { ...emptyPlan('test'), robots: 'REPAIR' as const };

describe('robots', () => {
  it('are there only when chosen', () => {
    expect(robotsOf(plan, index)).toBe('REPAIR');
    expect(robotsOf(emptyPlan('test'), index)).toBe('NONE');
  });

  it('carry items also when there is a workshop', () => {
    expect((['NONE', 'REPAIR', 'TRANSPORT', 'WORKSHOP'] as const).filter(carryItems)).toEqual(['TRANSPORT', 'WORKSHOP']);
  });

  it('are left out on a space platform and in datasets without roboports', () => {
    expect(robotsOf({ ...plan, planetId: 'nauvis' }, index)).toBe('REPAIR');
    expect(robotsOf({ ...plan, planetId: 'platform' }, index)).toBe('NONE');
    expect(hasRobots(plan, new GameIndex(dataset))).toBe(false);
  });
});
