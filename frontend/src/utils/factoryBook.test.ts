import { deflateSync, inflateSync } from 'node:zlib';
import { expect, it } from 'vitest';
import { appendPages, factoryBook } from './factoryBook';

const encode = (data: object) => '0' + deflateSync(JSON.stringify(data)).toString('base64');
const version = 562954248224768;
const plant = { blueprint: { version, entities: [{ name: 'nuclear-reactor' }, { name: 'heat-pipe' }] } };

it.each([
  { blueprint: { version, entities: [{ name: 'assembling-machine-2' }] } },
  { blueprint_book: { version, blueprints: [{ index: 0, blueprint: { version, 'absolute-snapping': true } }] } },
])('keeps the factory and its snapping separate from the power plant', async (factory) => {
  const name = 'Huta "Żelazo"';
  const text = await factoryBook(name, encode(factory), encode(plant));
  expect(text[0]).toBe('0');
  const root = JSON.parse(inflateSync(Buffer.from(text.slice(1), 'base64')).toString());
  expect(root.blueprint_book).toEqual({
    item: 'blueprint-book', version, label: name, active_index: 0,
    blueprints: [{ index: 0, ...factory }, { index: 1, ...plant }],
  });
});

it('rejects mixed game versions', async () => {
  await expect(factoryBook('Test', encode({ blueprint: { version: 1 } }), encode(plant))).rejects.toThrow('Wersje');
});

it('keeps the factory first and numbers every additional recycling page', async () => {
  const pages = ['Scrap × 4', 'Battery × 2'].map(label => ({ blueprint: { version, label } }));
  const text = await appendPages('Test', encode(plant), pages.map(encode));
  const result = JSON.parse(inflateSync(Buffer.from(text.slice(1), 'base64')).toString());
  expect(result.blueprint_book.blueprints).toEqual([plant, ...pages].map((p, index) => ({ index, ...p })));
});
