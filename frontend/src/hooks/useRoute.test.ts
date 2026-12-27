import { describe, expect, it } from 'vitest';
import { parseHash, routeHref } from './useRoute';

describe('addresses', () => {
  it('carry the open element, whatever characters its id has', () => {
    expect(parseHash(routeHref('calculator', 'mine:iron-ore/x'))).toEqual({
      route: 'calculator',
      selectedId: 'mine:iron-ore/x',
    });
    expect(parseHash(routeHref('machines'))).toEqual({ route: 'machines', selectedId: undefined });
  });

  it('fall back to the dashboard', () => {
    expect(['', '#/nowhere', '#/dashboard'].map((hash) => parseHash(hash).route)).toEqual(Array(3).fill('dashboard'));
    expect(parseHash('#/resources/%E0%A4%A')).toEqual({ route: 'resources' });
  });
});
