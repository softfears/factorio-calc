import { expect, it } from 'vitest';
import { looksLikeBlueprint } from './blueprintText';

it('recognises text copied from the game', () => {
  expect(looksLikeBlueprint('0eNqVkMFqwzAMhl9l+OwUkjZd61cZoyi')).toBe(true);
  expect(looksLikeBlueprint('\n{"blueprint_book": {}}')).toBe(true);
  expect(looksLikeBlueprint('0 iron plates')).toBe(false);
  expect(looksLikeBlueprint('{"name": "projekt"}')).toBe(false);
});
