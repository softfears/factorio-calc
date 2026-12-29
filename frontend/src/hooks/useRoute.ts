import { useSyncExternalStore } from 'react';

export const ROUTES = ['dashboard', 'calculator', 'planner', 'world', 'power', 'resources', 'machines', 'guide', 'settings'] as const;
export type Route = (typeof ROUTES)[number];

/** Address of a tab, optionally with one of its elements open, e.g. `#/resources/iron-ore`. */
export function routeHref(route: Route, selectedId?: string): string {
  return selectedId === undefined ? `#/${route}` : `#/${route}/${encodeURIComponent(selectedId)}`;
}

export function parseHash(hash: string): { route: Route; selectedId?: string } {
  const [path = '', id = ''] = hash.replace(/^#\/?/, '').split('/');
  const route = ROUTES.find((known) => known === path) ?? 'dashboard';
  try {
    return { route, selectedId: id === '' ? undefined : decodeURIComponent(id) };
  } catch {
    return { route };
  }
}

function subscribe(onChange: () => void): () => void {
  window.addEventListener('hashchange', onChange);
  return () => window.removeEventListener('hashchange', onChange);
}

const useHash = () => useSyncExternalStore(subscribe, () => window.location.hash);

/** Flat tabs need only the address hash, so there is no router library. */
export function useRoute(): Route {
  return parseHash(useHash()).route;
}

/** The element open in a tab. It lives in the address, so other tabs can link straight to it. */
export function useSelection(route: Route): [string | undefined, (id: string | undefined) => void] {
  const current = parseHash(useHash());
  const select = (id: string | undefined) => window.location.replace(routeHref(route, id));
  return [current.route === route ? current.selectedId : undefined, select];
}
