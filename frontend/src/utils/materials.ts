import type { ExportedBlueprint } from '../types/blueprint';
import type { GameIndex } from './gameIndex';

export interface NeededPart {
  itemId: string;
  count: number;
}

/** Everything that the player has to hold to build a blueprint, as many times as it is pasted, most numerous first. */
export function neededParts({ content, copies, flooring }: Pick<ExportedBlueprint, 'content' | 'copies' | 'flooring'>, index: GameIndex): NeededPart[] {
  const counts = new Map<string, number>();
  const add = (itemId: string, count: number) => {
    if (index.items.has(itemId)) counts.set(itemId, (counts.get(itemId) ?? 0) + count * copies);
  };
  content.others.forEach(({ name, count }) => add(name, count));
  for (const { machineId, count, setup } of content.machines) {
    add(machineId, count);
    setup.modules?.forEach((module) => add(module.moduleId, module.count * count));
  }
  if (flooring) add(flooring.itemId, flooring.count);
  return [...counts].map(([itemId, count]) => ({ itemId, count })).sort((one, other) => other.count - one.count);
}

/** What the player still lacks. Parts about which nothing was said count as lacking. */
export const missingParts = (needed: NeededPart[], owned: Readonly<Record<string, number>>): NeededPart[] =>
  needed.map(({ itemId, count }) => ({ itemId, count: count - (owned[itemId] ?? 0) })).filter(({ count }) => count > 0);
