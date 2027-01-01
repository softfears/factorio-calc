import { createElement } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { expect, it, vi } from 'vitest';
import { SmeltingPicker } from './SmeltingPicker';

it('does not expose integrated furnaces, even for an old project', () => {
  const html = renderToStaticMarkup(createElement(SmeltingPicker, { smelting: 'INCLUDED', direction: 'HORIZONTAL', onChange: vi.fn() }));
  expect(html).not.toContain('Razem z fabryką');
  expect(html).toContain('Centrum obok fabryki');
  expect(html).toContain('Osobno');
  expect(html).toContain('Gdzie ma stać centrum przepalania');
});

it('keeps the dedicated city block layout without showing the removed setting', () => {
  const html = renderToStaticMarkup(createElement(SmeltingPicker, { smelting: 'CENTRE_WEST', isCity: true, onChange: vi.fn() }));
  expect(html).not.toContain('Razem z fabryką');
  expect(html).not.toContain('Centrum obok fabryki');
  expect(html).toContain('Piece w blokach kolejowych');
  expect(html).toContain('Osobno');
});
