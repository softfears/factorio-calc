import { describe, expect, it } from 'vitest';
import type { PlaceNeed } from '../types/powerPlant';
import { choicesFor, missingPlantChoices, orderedMegawatts } from './powerPlant';

const need = { fullWatts: 40e6, capacityWatts: 10e6 } as PlaceNeed;
const steam = { sourceId: 'steam', poles: ['medium-electric-pole'], usesBelt: true };

describe('orderedMegawatts', () => {
  it('adds the reserve to the whole need, not to the gap', () => {
    expect(orderedMegawatts({ goal: 'ADD', reserve: 0.5 }, need)).toBe(50);
    expect(orderedMegawatts({ goal: 'REPLACE', reserve: 0.5 }, need)).toBe(60);
  });
  it('rounds up, so that the plant covers the need', () => {
    expect(orderedMegawatts({ goal: 'REPLACE', reserve: 0 }, { ...need, fullWatts: 40.01e6 })).toBe(40.1);
  });
  it('orders nothing until the size is known or when there is enough', () => {
    expect(orderedMegawatts({ goal: 'ADD' }, need)).toBeUndefined();
    expect(orderedMegawatts({ goal: 'OWN' }, need)).toBeUndefined();
    expect(orderedMegawatts({ goal: 'ADD', reserve: 0 }, { ...need, capacityWatts: 50e6 })).toBeUndefined();
  });
});

describe('missingPlantChoices', () => {
  it('starts with nothing chosen', () => {
    expect(missingPlantChoices({}, undefined, false)).toEqual(['ile prądu ma dać elektrownia', 'rodzaj elektrowni']);
  });
  it('asks only about what this plant uses', () => {
    expect(missingPlantChoices({ goal: 'OWN', megawatts: 5 }, steam, true)).toEqual(['paliwo', 'taśma z paliwem', 'słupy']);
    expect(missingPlantChoices({ goal: 'OWN', megawatts: 5, poleId: 'substation' }, { ...steam, usesBelt: false }, false)).toEqual([]);
  });
});

it('games with one planet do not name it', () => {
  const only = { planetId: 'nauvis', canBuild: true, sources: [] };
  expect(choicesFor([only], undefined)).toBe(only);
  expect(choicesFor([only, { ...only, planetId: 'gleba' }], undefined)).toBeUndefined();
});
