import { describe, expect, it } from 'vitest';
import type { Finding } from '../../types/world';
import { GameIndex } from '../../utils/gameIndex';
import { dataset } from '../../utils/testData';
import { adviceFor } from './findingTexts';
import { isExtension } from './useOpenInPlanner';

const index = new GameIndex(dataset);
const finding = (part: Partial<Finding>): Finding => ({
  kind: 'NO_RECIPE',
  severity: 'WARNING',
  items: [],
  stopsScience: false,
  affected: [],
  steps: [],
  spare: [],
  places: [],
  ...part,
});

describe('adviceFor', () => {
  it('names the item, the machines and the shortage', () => {
    const { title, why } = adviceFor(finding({ kind: 'TOO_FEW_MACHINES', items: ['iron-plate'], count: 22, perMinute: 253.8 }), index);
    expect(title).toBe('Za mało maszyn: Iron plate');
    expect(why).toContain('(22)');
    expect(why).toContain('253,8/min');
  });

  it('shortens a long list of items', () => {
    const { title } = adviceFor(finding({ kind: 'NOT_PRODUCED', items: ['iron-ore', 'iron-plate', 'coal', 'uranium-235', 'uranium-238'], count: 1 }), index);
    expect(title).toBe('Nikt tu nie produkuje: Iron ore, Iron plate, Coal i 2 inne');
  });

  it('gives the numbers of a power plant only when they are known', () => {
    const text = (part: Partial<Finding>) => adviceFor(finding({ kind: 'GENERATORS_STARVED', count: 2, ...part }), index).why;
    expect(text({ watts: 5e6, capacityWatts: 9e6 })).toContain('9 MW');
    expect(text({})).toBe('Maszyny są połączone z elektrownią, która stoi. 2 maszyny stoją.');
  });

  it('says how many laboratories are enough', () => {
    const { why } = adviceFor(finding({ kind: 'LABS_TOO_FAST', items: ['chemical-science-pack'], count: 50, lost: 21, perMinute: 101.25 }), index);
    expect(why).toContain('Masz ich 50, a wystarczy 29.');
  });

  it('copes with buildings and states it does not know', () => {
    const { title } = adviceFor(finding({ kind: 'BUILDING_FAULT', buildingId: 'strange-thing', status: 'new_status', count: 3 }), index);
    expect(title).toBe('Nie działa: strange-thing (3)');
  });
});

describe('isExtension', () => {
  it('is new production of a known size', () => {
    expect(isExtension(finding({ kind: 'TOO_FEW_MACHINES', items: ['coal'], perMinute: 5 }))).toBe(true);
    expect(isExtension(finding({ kind: 'NOT_DELIVERED', items: ['coal'], perMinute: 5 }))).toBe(false);
    expect(isExtension(finding({ kind: 'NOT_PRODUCED', items: ['coal'], perMinute: 0 }))).toBe(false);
  });
});
