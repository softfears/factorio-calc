import { describe, expect, it } from 'vitest';
import { flooringOf, flooringsFor } from './floorings';
import { GameIndex } from './gameIndex';
import { emptyPlan } from './plan';
import { dataset } from './testData';

const concrete = { id: 'concrete', name: 'Concrete', walkingSpeed: 1.4 };
const platforms = dataset.planets.slice(0, 1).map((planet) => ({ ...planet, id: 'platform', surface: 'space-platform' }));
const index = new GameIndex({ ...dataset, floorings: [concrete], planets: [...dataset.planets, ...platforms] });
const plan = { ...emptyPlan('test'), flooringId: 'concrete' };

describe('floorings', () => {
  it('are offered on planets and in plans without one', () => {
    expect(flooringsFor(plan, index)).toEqual([concrete]);
    expect(flooringOf({ ...plan, planetId: 'nauvis' }, index)).toEqual(concrete);
  });

  it('are not chosen at first', () => {
    expect(flooringOf(emptyPlan('test'), index)).toBeUndefined();
  });

  it('are left out on a space platform, even when the plan had one before', () => {
    expect(flooringsFor({ ...plan, planetId: 'platform' }, index)).toEqual([]);
    expect(flooringOf({ ...plan, planetId: 'platform' }, index)).toBeUndefined();
  });
});
