import type { BlueprintPort, DrawnEntity } from '../types/blueprint';
import { entityKind } from './blueprintView';

/** Steps by quarter turns clockwise from north. */
const STEPS = [
  { x: 0, y: -1 },
  { x: 1, y: 0 },
  { x: 0, y: 1 },
  { x: -1, y: 0 },
] as const;
/** The longest underground belt in the game ends this many tiles ahead. */
const LONGEST_TUNNEL = 11;

const key = (x: number, y: number) => `${x},${y}`;
const stepOf = (turns: number) => STEPS[turns % 4] ?? STEPS[0];

function tilesOf({ x, y, width, height }: DrawnEntity) {
  return Array.from({ length: width * height }, (_, at) => ({ x: x + (at % width), y: y + Math.floor(at / width) }));
}

/**
 * Items on the belts of a blueprint, followed from the inputs and from the inserters that empty machines. Belts that
 * are missing in the result carry something unknown.
 *
 * `productsOf` gives the products of a machine group. For a group without a known recipe, as with furnaces, it is asked
 * again with every item that reaches a machine.
 */
export function beltItems(
  drawing: DrawnEntity[],
  ports: BlueprintPort[],
  productsOf: (groupId: string, received?: string) => string[],
): Map<DrawnEntity, string[]> {
  const belts = new Map<string, DrawnEntity>();
  const machines = new Map<string, DrawnEntity>();
  const inserters: DrawnEntity[] = [];
  for (const entity of drawing) {
    const kind = entityKind(entity.name, entity.groupId !== undefined);
    if (kind === 'inserter') inserters.push(entity);
    else if (kind === 'belt' || kind === 'underground' || kind === 'splitter') tilesOf(entity).forEach(({ x, y }) => belts.set(key(x, y), entity));
    else if (kind === 'machine') tilesOf(entity).forEach(({ x, y }) => machines.set(key(x, y), entity));
  }

  const carried = new Map<DrawnEntity, string[]>();
  const open: { belt: DrawnEntity; itemId: string }[] = [];
  const put = (belt: DrawnEntity | undefined, itemId: string) => {
    if (!belt) return;
    const items = carried.get(belt) ?? [];
    if (items.includes(itemId)) return;
    carried.set(belt, [...items, itemId]);
    open.push({ belt, itemId });
  };

  for (const { itemId, isInput, x, y } of ports) if (isInput) put(belts.get(key(x, y)), itemId);
  /** Belts that machines of an unknown recipe fill, and such machines by the belt that supplies them. */
  const filled = new Map<DrawnEntity, DrawnEntity[]>();
  const supplied = new Map<DrawnEntity, DrawnEntity[]>();
  for (const { name, x, y, turns } of inserters) {
    const step = stepOf(turns);
    const reach = name.startsWith('long-handed') ? 2 : 1;
    const from = key(x + step.x * reach, y + step.y * reach);
    const to = key(x - step.x * reach, y - step.y * reach);
    const machine = machines.get(from) ?? machines.get(to);
    const belt = belts.get(from) ?? belts.get(to);
    if (!machine?.groupId || !belt) continue;
    const products = productsOf(machine.groupId);
    const isEmptying = machines.get(from) === machine;
    if (products.length === 0) {
      if (isEmptying) filled.set(machine, [...(filled.get(machine) ?? []), belt]);
      else supplied.set(belt, [...(supplied.get(belt) ?? []), machine]);
    } else if (isEmptying) products.forEach((product) => put(belt, product));
  }

  const exits = new Set<DrawnEntity>();
  for (let next = open.pop(); next; next = open.pop()) {
    const { belt, itemId } = next;
    for (const machine of supplied.get(belt) ?? []) {
      for (const product of productsOf(machine.groupId ?? '', itemId)) filled.get(machine)?.forEach((target) => put(target, product));
    }
    const step = stepOf(belt.turns);
    if (entityKind(belt.name, false) === 'underground' && !exits.has(belt)) {
      for (let distance = 1; distance <= LONGEST_TUNNEL; distance++) {
        const exit = belts.get(key(belt.x + step.x * distance, belt.y + step.y * distance));
        if (exit?.name !== belt.name || exit.turns !== belt.turns) continue;
        exits.add(exit);
        put(exit, itemId);
        break;
      }
      continue;
    }
    for (const { x, y } of tilesOf(belt)) {
      const ahead = belts.get(key(x + step.x, y + step.y));
      if (ahead && ahead !== belt && ahead.turns !== (belt.turns + 2) % 4) put(ahead, itemId);
    }
  }
  return carried;
}
