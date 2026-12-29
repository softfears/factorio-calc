import type { GameDataset, Item, Recipe } from '../types/gameData';

/**
 * Laboratories that use up science packs without a technology being chosen, e.g.
 * `laboratories:60:automation+logistic`: length of the research cycle and the packs. The item and
 * its recipe share the id and are made on demand, as in the backend. A unit of the item is one pack of each kind.
 */
export const WORK_PREFIX = 'laboratories:';

/** Left out of the ids, which become parts of other ids. */
const PACK_SUFFIX = '-science-pack';

export const laboratoryWorkId = (packs: readonly string[], cycle: number) =>
  `${WORK_PREFIX}${cycle}:${packs.map((pack) => pack.replace(PACK_SUFFIX, '')).join('+')}`;

export const isLaboratoryWork = (id: string) => id.startsWith(WORK_PREFIX);

/** Packs that such laboratories use up. */
export const packsOfWork = (id: string): string[] => (id.split(':')[2] ?? '').split('+').map((pack) => `${pack}${PACK_SUFFIX}`);

export function laboratoryRecipe(dataset: GameDataset, id: string): Recipe | undefined {
  const [, seconds, packs] = /^laboratories:([1-9]\d*):(.+)$/.exec(id) ?? [];
  if (!seconds || !packs) return undefined;
  const technology = dataset.recipes.find(({ kind }) => kind === 'RESEARCH');
  return {
    id,
    name: 'Laboratoria',
    kind: 'RESEARCH',
    categories: technology?.categories ?? ['research'],
    seconds: Number(seconds),
    ingredients: packs.split('+').map((pack) => ({ item: `${pack}${PACK_SUFFIX}`, amount: 1 })),
    products: [{ item: id, amount: 1 }],
    icon: dataset.machines.find(({ kind }) => kind === 'LABORATORY')?.icon,
    allowedEffects: technology?.allowedEffects,
  };
}

export function laboratoryItem(dataset: GameDataset, id: string): Item | undefined {
  const recipe = laboratoryRecipe(dataset, id);
  return recipe && { id, name: 'Zużyta nauka', type: 'RESEARCH', group: '', icon: recipe.icon };
}
