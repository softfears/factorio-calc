import { describe, expect, it } from 'vitest';
import type { TrialProduct } from '../../types/trial';
import type { GameIndex } from '../../utils/gameIndex';
import { faultText, shortInputsText, verdictOf } from './trialTexts';

const items = new Map([
  ['iron-ore', { type: 'ITEM' }],
  ['water', { type: 'FLUID' }],
]);
const index = { items, itemName: (id: string) => `[${id}]`, recipeName: (id: string) => `[${id}]`, machineName: (id: string) => `[${id}]` } as unknown as GameIndex;
const product = (itemId: string, measured: number): TrialProduct => ({ itemId, kind: 'MADE', planned: 1, measured });

describe('verdictOf', () => {
  it('warns that the start takes longer without the stock of the trial', () => {
    const status = { minutes: 15, products: [product('red', 1), product('green', 1.01)] };
    expect(verdictOf(status, { works: true, isComplete: true }, 'FULL', index)).toContain('zacznie z pustymi taśmami');
  });

  it('does not call a factory that lives on its stock a working one', () => {
    const status = { minutes: 150, products: [product('red', 1)] };
    expect(verdictOf(status, { works: false, isComplete: false }, 'FULL', index)).toContain('częściowo z zapasu');
  });

  it('names the product that is furthest from its plan', () => {
    const status = { minutes: 60, products: [product('red', 0.9), product('green', 0.5)] };
    expect(verdictOf(status, { works: false, isComplete: true }, 'REDUCED', index)).toBe('Przy dostawach o 30% mniejszych fabryka robi 50% planu: [green].');
  });

  it('does not judge a factory that had too little time', () => {
    const status = { minutes: 40, products: [product('red', 0)] };
    const text = verdictOf(status, { works: false, isComplete: false }, 'FULL', index);
    expect(text).toContain('nie robi wcale: [red]');
    expect(text).toContain('mogła się jeszcze nie rozpędzić');
  });
});

describe('shortInputsText', () => {
  it('explains a shortage by the supply that was chosen', () => {
    expect(shortInputsText(['iron-ore'], 'REDUCED', index)).toContain('a nie błąd w fabryce');
    expect(shortInputsText(['iron-ore'], 'ONE_LANE', index)).toContain('obie strony taśm');
  });

  it('does not speak of lanes of a pipe', () => {
    expect(shortInputsText(['water'], 'ONE_LANE', index)).toContain('droga jest przerwana');
  });
});

describe('faultText', () => {
  it('says what does not arrive', () => {
    expect(faultText({ kind: 'LACKS_INGREDIENTS', recipeId: 'gear', items: ['a', 'b', 'c'], x: 0, y: 0 }, index)).toBe('[gear]: nie dociera [a], [b] i [c]');
  });

  it('says what a stray item holds up', () => {
    expect(faultText({ kind: 'BLOCKS_THE_BELT', items: ['a', 'b'], x: 0, y: 0 }, index)).toBe('Taśma: [a] nie ma dalej odbiorcy i zatrzyma [b]');
  });
});
