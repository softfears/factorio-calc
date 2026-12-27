import type { FactoryLayout } from '../types/layout';

/** The backend gives this id to the group of furnaces; factories added later put their own prefix before it. */
const GROUP = /(^|\/)group\/smelting$/;

/** Elements of the parts that only smelt ore, when they are kept apart from the rest of the factory. */
export function separateSmelting({ groups }: Pick<FactoryLayout, 'groups'>): ReadonlySet<string> {
  return new Set((groups ?? []).filter(({ id }) => GROUP.test(id)).flatMap(({ nodeIds }) => nodeIds));
}
