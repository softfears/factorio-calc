import { describe, expect, it } from 'vitest';
import { beltColor, entityKind, fittingTile, portLabels, startingTile } from './blueprintView';

const port = (itemId: string, x: number, isInput = true) => ({ itemId, isInput, perSecond: 1, x, y: 0 });

describe('preview of a blueprint', () => {
  it('tells belts, underground belts and splitters of every tier apart', () => {
    expect(entityKind('express-transport-belt', false)).toBe('belt');
    expect(entityKind('underground-belt', false)).toBe('underground');
    expect(entityKind('fast-splitter', false)).toBe('splitter');
    expect(entityKind('pipe-to-ground', false)).toBe('pipe');
    expect(entityKind('stone-furnace', true)).toBe('machine');
    expect(new Set(['transport-belt', 'fast-splitter', 'express-underground-belt', 'turbo-transport-belt'].map(beltColor)).size).toBe(4);
  });

  it('fits a small blueprint and keeps a tall one readable', () => {
    const frame = { width: 800, height: 400 };
    expect(startingTile({ width: 40, height: 40 }, frame)).toBe(10);
    expect(fittingTile({ width: 100, height: 400 }, frame)).toBe(1);
    expect(startingTile({ width: 100, height: 400 }, frame)).toBe(8);
    expect(startingTile({ width: 400, height: 400 }, frame)).toBe(2);
  });

  it('puts one icon over neighbouring belts with the same item', () => {
    const labels = portLabels([port('iron', 3), port('iron', 0), port('copper', 20), port('gear', 5, false)], true, 10, 20);
    expect(labels.map(({ itemId, x, ports }) => [itemId, x, ports.length])).toEqual([
      ['iron', 20, 2],
      ['copper', 205, 1],
    ]);
  });

  it('spreads icons that would overlap', () => {
    const xs = portLabels([port('a', 10), port('b', 11), port('c', 12)], true, 10, 20).map(({ x }) => x);
    expect(xs).toEqual([95, 115, 135]);
  });
});
