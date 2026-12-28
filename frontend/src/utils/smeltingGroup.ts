import type { FactoryLayout } from '../types/layout';
import { removeElements } from './layoutEdit';

/** The backend gives this id to the group of furnaces; factories added later put their own prefix before it. */
const GROUP = /(^|\/)group\/smelting$/;

/** Elements of the parts that only smelt ore, when they are kept apart from the rest of the factory. */
export function separateSmelting({ groups }: Pick<FactoryLayout, 'groups'>): ReadonlySet<string> {
  return new Set((groups ?? []).filter(({ id }) => GROUP.test(id)).flatMap(({ nodeIds }) => nodeIds));
}

/** Separate furnaces are not drawn on the plan. `true` brings their frame back; nothing else has to change. */
const SHOW_SEPARATE_SMELTING: boolean = false;

/** Separate furnaces and everything that serves only them, such as ore drills added by an optimization. */
export function hiddenSmelting(layout: FactoryLayout, isShown = SHOW_SEPARATE_SMELTING): ReadonlySet<string> {
  const hidden = new Set(isShown ? [] : separateSmelting(layout));
  if (hidden.size === 0) return hidden;
  const users = usersOf(layout);
  for (let before = 0; before !== hidden.size; ) {
    before = hidden.size;
    for (const [id, targets] of users) if (targets.every((target) => hidden.has(target))) hidden.add(id);
  }
  return hidden;
}

/** The part of the project that the plan draws. The rest stays in calculations and in the export. */
export function shownLayout(layout: FactoryLayout, hidden = hiddenSmelting(layout)): FactoryLayout {
  if (hidden.size === 0) return layout;
  return removeElements(layout, [...hidden], []);
}

/** Removes elements together with the hidden furnaces that are left with nothing to feed: nobody could select them. */
export function removeShown(layout: FactoryLayout, nodeIds: string[], edgeIds: string[]): FactoryLayout {
  const left = removeElements(layout, nodeIds, edgeIds);
  const hidden = hiddenSmelting(layout);
  const useless = [...hidden].filter((id) => shownUsers(left, id, hidden).length === 0);
  return useless.length > 0 ? removeElements(left, useless, []) : left;
}

/** The element itself, or the first drawn ones that a hidden element feeds. */
export function shownUsers(layout: FactoryLayout, id: string, hidden = hiddenSmelting(layout)): string[] {
  const users = usersOf(layout);
  const reached = new Set([id]);
  // A set also visits what is added to it on the way.
  for (const step of reached) if (hidden.has(step)) users.get(step)?.forEach((user) => reached.add(user));
  return [...reached].filter((step) => !hidden.has(step));
}

function usersOf({ edges }: FactoryLayout): Map<string, string[]> {
  const users = new Map<string, string[]>();
  for (const { source, target } of edges) {
    const known = users.get(source);
    if (known) known.push(target);
    else users.set(source, [target]);
  }
  return users;
}
