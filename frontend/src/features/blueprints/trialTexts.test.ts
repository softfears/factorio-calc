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
  it('tells how long the factory takes to start, once it is known', () => {
    const status = { minutes: 15, products: [product('red', 1), product('green', 1.01)] };
    expect(verdictOf(status, { works: true, isComplete: true }, 'FULL', index)).toBe('Działa. Przy pełnych taśmach na wejściach fabryka trzyma cały plan.');
    expect(verdictOf(status, { works: true, startMinutes: 40, isComplete: true }, 'FULL', index)).toContain('Od pustych taśm rozpędza się około 40 minut gry.');
  });

  it('names what a factory lacks before its products run out', () => {
    const status = { minutes: 15, products: [product('red', 1)] };
    expect(verdictOf(status, { works: false, lacking: 'gear', isComplete: true }, 'FULL', index)).toBe('Przy pełnych taśmach na wejściach fabryka nie utrzyma planu. Powstaje za mało: [gear].');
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

  it('says which pipe is too long', () => {
    expect(faultText({ kind: 'PIPE_TOO_LONG', items: ['a'], x: 0, y: 0 }, index)).toBe('Rura ([a]): ma ponad 320 kratek bez pompy, więc w grze nic nią nie płynie. Wstaw w nią pompę');
  });

  it('says which station gets nothing', () => {
    expect(faultText({ kind: 'WRONG_CARGO', items: ['a'], x: 0, y: 0 }, index)).toBe('Stacja: pociągi nie przywiozą tu [a] albo przywiozą coś innego');
  });
});
