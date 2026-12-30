import { describe, expect, it } from 'vitest';
import type { RepairOutcome } from '../../types/repair';
import { arrangementText, attemptText, hasReinforcement, outcomeText, sharesOf } from './repairTexts';

const reinforcement = { machines: {}, belts: {} };
const outcome: RepairOutcome = { changes: { reinforcement }, works: false, isBetter: false, before: 0.72, after: 0.72 };

describe('outcomeText', () => {
  it('says that the blueprint is new only when it is', () => {
    expect(outcomeText({ ...outcome, works: true, isBetter: true, after: 1 })).toContain('trzyma cały plan');
    expect(outcomeText({ ...outcome, works: true, before: 1, after: 1 })).toContain('nic się w niej nie zmieniło');
    expect(outcomeText({ ...outcome, isBetter: true, after: 0.91 })).toMatch(/było 72\s?% planu, a jest 91\s?%/);
    expect(outcomeText(outcome)).toContain('bez zmian');
  });
});

describe('attemptText', () => {
  it('never shows the whole plan for a factory that misses it', () => {
    expect(attemptText({ changes: { reinforcement }, result: 'BELOW_PLAN', reached: 0.999 })).toMatch(/^99\s?% planu$/);
  });
});

describe('arrangementText', () => {
  it('names only what has changed', () => {
    expect(arrangementText({ reinforcement }, { reinforcement, compactness: 'TIGHT' })).toBeUndefined();
    expect(arrangementText({ reinforcement }, { reinforcement, compactness: 'NORMAL' })).toBe('Kompaktowość: Zwykły zamiast Ciasny.');
    expect(arrangementText({ reinforcement }, { reinforcement, cityBlockSize: 128 })).toContain('128 × 128');
  });
});

describe('reinforcement', () => {
  it('starts with the largest share', () => {
    expect(sharesOf({ a: 0.1, b: 0.4 }).map(([id]) => id)).toEqual(['b', 'a']);
    expect(hasReinforcement(reinforcement)).toBe(false);
    expect(hasReinforcement({ machines: { a: 0.1 }, belts: {} })).toBe(true);
  });
});
