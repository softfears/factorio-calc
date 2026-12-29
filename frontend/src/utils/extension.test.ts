import { describe, expect, it } from 'vitest';
import { baseNodes, extensionOf, laboratoriesSoFar, packsSoFar } from './extension';

const [RED, GREEN, BLUE] = ['automation-science-pack', 'logistic-science-pack', 'chemical-science-pack'] as const;
const have = new Map([
  [RED, 45],
  [GREEN, 45],
]);
const amounts = ({ targets }: ReturnType<typeof extensionOf>) => targets.map(({ itemId, amount }) => [itemId, amount]);

describe('extensionOf', () => {
  it('makes only the packs that the base lacks', () => {
    expect(amounts(extensionOf([RED, GREEN, BLUE], have, 45))).toEqual([[BLUE, 45]]);
  });

  it('adds the difference when the base gives too little', () => {
    expect(amounts(extensionOf([RED, GREEN, BLUE], have, 90))).toEqual([[RED, 45], [GREEN, 45], [BLUE, 90]]);
  });

  it('has nothing to do when the base gives enough', () => {
    expect(extensionOf([RED], have, 30, 30).targets).toEqual([]);
  });

  it('gives new laboratories what is new and leaves the rest for the present ones', () => {
    const extension = extensionOf([RED, GREEN, BLUE], have, 90, 30);
    expect(extension.laboratories).toBe(45);
    expect(extension.imports).toEqual([]);
    expect(extension.targets).toHaveLength(2);
    expect(extension.targets[1]).toMatchObject({ itemId: BLUE, amount: 45 });
  });

  it('lets new laboratories take present packs from the base, as many as it gives', () => {
    const extension = extensionOf([BLUE], have, 60, 30);
    expect(extension.imports).toEqual([RED, GREEN]);
    expect(extension.laboratories).toBe(45);
    expect(extension.targets.at(-1)).toMatchObject({ itemId: BLUE, amount: 15 });
  });

  it('makes whole packs for laboratories when the base has none', () => {
    const extension = extensionOf([RED, BLUE], new Map([[RED, 36]]), 60, 30, 0);
    expect(extension).toMatchObject({ laboratories: 60, imports: [], made: [{ itemId: RED, perMinute: 60 }, { itemId: BLUE, perMinute: 60 }] });
    expect(extension.targets).toHaveLength(1);
  });

  it('adds laboratories alone when only they are missing', () => {
    expect(extensionOf([RED, GREEN], have, 45, 30, 20)).toMatchObject({ laboratories: 25, imports: [RED, GREEN], made: [] });
    expect(extensionOf([RED, GREEN], have, 45, 30, 50).targets).toEqual([]);
  });
});

describe('packsSoFar', () => {
  it('counts what earlier extensions of the project add', () => {
    const base = { packs: [{ itemId: RED, perMinute: 45, isUnlocked: true }, { itemId: BLUE, perMinute: 0, isUnlocked: true }], spare: [], laboratories: 1, laboratoriesPerMinute: 45, hasBlueprint: true, hasTerrain: true };
    const layout = { nodes: [{ id: 'n', type: 'MACHINES' as const, recipeId: BLUE, x: 0, y: 0 }], edges: [] };
    const targets = [{ itemId: BLUE, amount: 0.25, unit: 'PER_SECOND' as const }, { itemId: 'laboratories:30:automation+chemical', amount: 45, unit: 'PER_MINUTE' as const }];
    expect([...packsSoFar(base, targets, layout)]).toEqual([[RED, 45], [BLUE, 60]]);
    expect(laboratoriesSoFar(base, targets)).toBe(90);
    expect(laboratoriesSoFar({ ...base, laboratoriesPerMinute: 0 }, [])).toBe(Infinity);
    expect(laboratoriesSoFar({ ...base, laboratories: 0 }, targets)).toBe(45);
  });
});

describe('baseNodes', () => {
  it('finds the machines that came from the world', () => {
    const groups = [{ id: 'group/base-1', name: 'Obecna baza', nodeIds: ['a'] }, { id: 'group/1', name: 'Nowa', nodeIds: ['b'] }];
    expect([...baseNodes({ nodes: [], edges: [], groups })]).toEqual(['a']);
  });
});
