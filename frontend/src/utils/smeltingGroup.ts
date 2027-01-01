import type { FactoryLayout } from '../types/layout';
import type { BusDirection, Smelting } from '../types/plan';
import { removeElements } from './layoutEdit';

export type CentreSide = Extract<Smelting, 'CENTRE_WEST' | 'CENTRE_EAST' | 'CENTRE_NORTH' | 'CENTRE_SOUTH'>;

/** Sides of the finished factory on the map. */
export const CENTRE_SIDES: { value: CentreSide; label: string }[] = [
  { value: 'CENTRE_WEST', label: 'Z lewej' },
  { value: 'CENTRE_EAST', label: 'Z prawej' },
  { value: 'CENTRE_NORTH', label: 'Nad fabryką' },
  { value: 'CENTRE_SOUTH', label: 'Pod fabryką' },
];

/** A main bus that runs to the right is one that runs down, turned to the left, so what older projects call its left side is below it. */
const OLDER_SIDES: Record<BusDirection, Record<Exclude<Smelting, CentreSide | 'INCLUDED' | 'SEPARATE'>, CentreSide>> = {
  VERTICAL: { CENTRE_LEFT: 'CENTRE_WEST', CENTRE_RIGHT: 'CENTRE_EAST' },
  HORIZONTAL: { CENTRE_LEFT: 'CENTRE_SOUTH', CENTRE_RIGHT: 'CENTRE_NORTH' },
};

/** @param direction of the main bus; `undefined` for a compact factory */
export function centreSide(smelting: Smelting | undefined, direction: BusDirection = 'VERTICAL'): CentreSide | undefined {
  if (smelting === undefined || smelting === 'INCLUDED' || smelting === 'SEPARATE') return undefined;
  return smelting === 'CENTRE_LEFT' || smelting === 'CENTRE_RIGHT' ? OLDER_SIDES[direction][smelting] : smelting;
}

/** Legacy integrated or unspecified furnaces become a separate centre at the incoming end of the factory. */
export const defaultCentre = (direction: BusDirection | undefined): CentreSide =>
  direction === 'HORIZONTAL' ? 'CENTRE_WEST' : 'CENTRE_NORTH';

export function normalSmelting(smelting: Smelting | undefined, direction: BusDirection | undefined): Smelting {
  return smelting === undefined || smelting === 'INCLUDED' ? defaultCentre(direction) : smelting;
}

export const isCentre = (smelting: Smelting | undefined): boolean => centreSide(smelting) !== undefined;

/** The inputs of a factory face its furnaces, so with those to the right or below it runs to the left or up. */
export const runsBackwards = (smelting: Smelting | undefined, direction: BusDirection = 'VERTICAL'): boolean =>
  centreSide(smelting, direction) === (direction === 'HORIZONTAL' ? 'CENTRE_EAST' : 'CENTRE_SOUTH');

/** What the side means for the rest of the factory. @param direction of the main bus; `undefined` for a compact factory */
export function centreHint(side: CentreSide, direction: BusDirection | undefined): string {
  const isHorizontal = direction === 'HORIZONTAL';
  const isAtEnd = isHorizontal === (side === 'CENTRE_WEST' || side === 'CENTRE_EAST');
  const from = { CENTRE_WEST: 'z lewej', CENTRE_EAST: 'z prawej', CENTRE_NORTH: 'od góry', CENTRE_SOUTH: 'od dołu' };
  if (!isAtEnd) {
    const edge = isHorizontal ? 'z lewej' : 'od góry';
    return `Ruda wchodzi ${from[side]}, a reszta surowców ${edge}. Taśmy z płytami omijają fabrykę i wchodzą do niej ${edge}.`;
  }
  return direction === undefined
    ? `Wszystkie surowce wchodzą ${from[side]}. Fabryka ustawia się wejściami do pieców, więc płyty mają najkrótszą drogę.`
    : `Wszystkie surowce wchodzą ${from[side]}. Main bus zaczyna się przy piecach i biegnie w przeciwną stronę, więc płyty mają najkrótszą drogę.`;
}

/** The backend gives these ids to the group of furnaces; factories added later put their own prefix before them. */
const SEPARATE = /(^|\/)group\/smelting$/;
const APART = /(^|\/)group\/smelting(-centre)?$/;

/** Elements of the parts that only smelt ore, when they are kept apart from the rest of the factory: separate or as a centre beside it. */
export function separateSmelting({ groups }: Pick<FactoryLayout, 'groups'>, ids = APART): ReadonlySet<string> {
  return new Set((groups ?? []).filter(({ id }) => ids.test(id)).flatMap(({ nodeIds }) => nodeIds));
}

/** Separate furnaces are not drawn on the plan. `true` brings their frame back; nothing else has to change. */
const SHOW_SEPARATE_SMELTING: boolean = false;

/** Separate furnaces and everything that serves only them, such as ore drills added by an optimization. */
export function hiddenSmelting(layout: FactoryLayout, isShown = SHOW_SEPARATE_SMELTING): ReadonlySet<string> {
  const hidden = new Set(isShown ? [] : separateSmelting(layout, SEPARATE));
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
