import { useSyncExternalStore } from 'react';

export const ROUTES = ['dashboard', 'calculator', 'planner', 'resources', 'machines', 'settings'] as const;
export type Route = (typeof ROUTES)[number];

export const routeHref = (route: Route) => `#/${route}`;

function currentRoute(): Route {
  const path = window.location.hash.replace(/^#\/?/, '');
  return ROUTES.find((route) => route === path) ?? 'dashboard';
}

function subscribe(onChange: () => void): () => void {
  window.addEventListener('hashchange', onChange);
  return () => window.removeEventListener('hashchange', onChange);
}

/** Six flat tabs need only the address hash, so there is no router library. */
export function useRoute(): Route {
  return useSyncExternalStore(subscribe, currentRoute);
}
