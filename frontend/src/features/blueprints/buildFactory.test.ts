import { compareSmelting } from './SmeltingComparison';
import { afterEach, expect, it, vi } from 'vitest';
import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { emptyPlan } from '../../utils/plan';
import { buildFactory, requestedPowerError } from './buildFactory';

const factory: ExportedFactory = {
  plan: emptyPlan('vanilla-2.1'), layout: { nodes: [], edges: [] }, name: 'Test', poles: {}, part: 'ALL', style: 'COMPACT', includePower: false,
};
const good: ExportedBlueprint = {
  text: 'good', ports: [], omissions: [], stocks: [], warnings: [], copies: 1,
  content: { index: 0, width: 1, height: 1, book: [], machines: [], others: [], drawing: [], warnings: [] },
  check: { state: 'FINE', machines: 5, faults: [], faultCount: 0, emptyBeacons: 0 },
};
const bad: ExportedBlueprint = { ...good, text: 'bad', check: { ...good.check, state: 'FAULTY', faultCount: 1 } };
afterEach(() => { vi.restoreAllMocks(); vi.unstubAllGlobals(); });

it('exports a sound blueprint once', async () => {
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValue(good);
  expect(await buildFactory(factory, new AbortController().signal)).toBe(good);
  expect(request).toHaveBeenCalledTimes(1);
});

it('reroutes faulty connections once without modifying the project', async () => {
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(bad).mockResolvedValueOnce(good);
  const result = await buildFactory(factory, new AbortController().signal);
  expect(result.text).toBe(good.text);
  expect(result.warnings).toHaveLength(1);
  expect(request.mock.calls[1]?.[0].plan.logistics.compactness).toBe('NORMAL');
  expect(factory.plan.logistics).toEqual({});
});

it('retains the diagnostics if the other layout lost machines', async () => {
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(bad).mockResolvedValueOnce({ ...good, check: { ...good.check, machines: 4 } });
  expect(await buildFactory(factory, new AbortController().signal)).toBe(bad);
});

it('compares total land across copies and rejects a smaller layout with a broken route', async () => {
  const original = { ...good, content: { ...good.content, width: 90, height: 100 } };
  const smaller = { ...good, content: { ...good.content, width: 30, height: 100 }, copies: 2 };
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(smaller).mockResolvedValue(bad);
  const result = await compareSmelting(factory, original, new AbortController().signal);
  expect(result.best?.blueprint).toBe(smaller);
  expect(result.best?.factory.plan.smelting).toBe('CENTRE_WEST');
  expect(result.skipped).toBe(1);
});

const nuclearFactory: ExportedFactory = {
  ...factory, includePower: true,
  plan: { ...factory.plan, power: { sourceId: 'nuclear', coverFactory: true, extraMegawatts: 0, groupedReactors: true } },
};
const nuclear: ExportedBlueprint = {
  ...good,
  // No drawing: large exports can omit the preview, but still include the actual entity inventory.
  content: { ...good.content, others: [
    { name: 'nuclear-reactor', count: 1 }, { name: 'heat-exchanger', count: 4 }, { name: 'steam-turbine', count: 8 },
  ] },
};

it('sends the entire factory including the power checkbox in the real HTTP request and the spacing retry', async () => {
  const fetcher = vi.fn()
    .mockResolvedValueOnce(Response.json({ ...nuclear, check: bad.check }))
    .mockResolvedValueOnce(Response.json(nuclear));
  vi.stubGlobal('fetch', fetcher);
  expect((await buildFactory(nuclearFactory, new AbortController().signal)).text).toBe(nuclear.text);
  expect(fetcher).toHaveBeenCalledTimes(2);
  for (const [url, options] of fetcher.mock.calls) {
    expect(url).toBe('/api/v1/blueprints/export');
    expect(JSON.parse(options.body)).toMatchObject({ includePower: true, plan: { power: nuclearFactory.plan.power } });
  }
  expect(JSON.parse(fetcher.mock.calls[1]?.[1].body).plan.logistics.compactness).toBe('NORMAL');
});

it('sends an explicit opt-out even when the plan has a nuclear plant', async () => {
  const fetcher = vi.fn().mockResolvedValue(Response.json(good));
  vi.stubGlobal('fetch', fetcher);
  expect(await buildFactory({ ...nuclearFactory, includePower: false }, new AbortController().signal)).toEqual(good);
  expect(JSON.parse(fetcher.mock.calls[0]?.[1].body).includePower).toBe(false);
});

it('does not present a factory without reactors as a completed integrated export', async () => {
  vi.spyOn(blueprintApi, 'export').mockResolvedValue(good);
  await expect(buildFactory(nuclearFactory, new AbortController().signal)).rejects.toThrow('nuclear-reactor');
  expect(requestedPowerError(nuclearFactory, good)).toBeInstanceOf(Error);
  expect(requestedPowerError(nuclearFactory, nuclear)).toBeUndefined();
});

it('keeps the original connected plant if an automatic retry loses it', async () => {
  const original = { ...nuclear, check: bad.check };
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(original).mockResolvedValueOnce(good);
  expect(await buildFactory(nuclearFactory, new AbortController().signal)).toBe(original);
});

it('rejects a retry that replaces a needed recipe with an unrelated machine', async () => {
  const original = { ...bad, content: { ...bad.content, machines: [
    { id: 'm', machineId: 'assembling-machine-2', recipeId: 'iron-gear-wheel', count: 5, setup: {} },
  ] } };
  const replaced = { ...good, content: { ...good.content, machines: [
    { id: 'm', machineId: 'assembling-machine-2', recipeId: 'copper-cable', count: 5, setup: {} },
  ] } };
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(original).mockResolvedValueOnce(replaced);
  expect(await buildFactory(factory, new AbortController().signal)).toBe(original);
});
