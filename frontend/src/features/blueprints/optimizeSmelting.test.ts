import { afterEach, expect, it, vi } from 'vitest';
import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { emptyPlan } from '../../utils/plan';
import { exportFactory, smeltingCandidates } from './optimizeSmelting';

const factory: ExportedFactory = {
  plan: emptyPlan('vanilla-2.1'), layout: { nodes: [], edges: [] }, name: 'Test',
  poles: {}, part: 'ALL', style: 'COMPACT', includePower: false,
};
const good: ExportedBlueprint = {
  text: 'original', ports: [], omissions: [], stocks: [], warnings: [], copies: 1,
  content: {
    index: 0, width: 90, height: 100, book: [], others: [], drawing: [], warnings: [],
    machines: [{ id: 'm', machineId: 'electric-furnace', recipeId: 'iron-plate', count: 8, setup: {} }],
  },
  check: { state: 'FINE', machines: 8, faults: [], faultCount: 0, emptyBeacons: 0 },
};

function sized(text: string, width: number, copies = 1): ExportedBlueprint {
  return { ...good, text, content: { ...good.content, width }, copies };
}
const signal = () => new AbortController().signal;
afterEach(() => vi.restoreAllMocks());

it('automatically exports every compatible arrangement and returns the smallest total area across copies', async () => {
  const west = sized('west', 30, 2);
  const east = sized('east', 25, 3);
  const north = sized('north', 80);
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(good)
    .mockResolvedValueOnce(west).mockResolvedValueOnce(east).mockResolvedValueOnce(north);
  const result = await exportFactory(factory, true, signal());
  expect(result.blueprint).toBe(west);
  expect(result.factory.plan.smelting).toBe('CENTRE_WEST');
  expect(result.smeltingSearch).toEqual({ tried: 4, skipped: 0 });
  expect(request.mock.calls.map(([f]) => f.plan.smelting)).toEqual([
    factory.plan.smelting, 'CENTRE_WEST', 'CENTRE_EAST', 'CENTRE_NORTH',
  ]);
  expect(factory.plan).toEqual(emptyPlan('vanilla-2.1'));
});

it('rejects broken, underproducing and warning-heavy alternatives even when they take less land', async () => {
  const bad = { ...sized('broken', 5), check: { ...good.check, state: 'FAULTY' as const, faultCount: 1 } };
  const lost = { ...sized('lost', 10), content: { ...good.content, width: 10, machines: [] } };
  const warned = { ...sized('warned', 20), warnings: ['Unconnected input'] };
  vi.spyOn(blueprintApi, 'export').mockImplementation(async ({ plan }) => {
    switch (plan.smelting) {
      case 'CENTRE_WEST': return bad;
      case 'CENTRE_EAST': return lost;
      case 'CENTRE_NORTH': return warned;
      default: return good;
    }
  });
  const result = await exportFactory(factory, true, signal());
  expect(result.blueprint).toBe(good);
  expect(result.smeltingSearch).toEqual({ tried: 4, skipped: 3 });
});

it('keeps the original position on equal area and skips failed requests', async () => {
  const selected: ExportedFactory = { ...factory, plan: { ...factory.plan, smelting: 'CENTRE_EAST' } };
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(good)
    .mockRejectedValueOnce(new Error('Cannot route'))
    .mockResolvedValue(sized('equal', 90));
  const result = await exportFactory(selected, true, signal());
  expect(result.factory).toBe(selected);
  expect(result.blueprint).toBe(good);
  expect(result.smeltingSearch).toEqual({ tried: 4, skipped: 1 });
});

it('prefers a verified layout over a faulty original, even if it is bigger', async () => {
  const bad = { ...good, check: { ...good.check, state: 'FAULTY' as const, faultCount: 1 } };
  const valid = sized('valid', 100);
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(bad).mockResolvedValueOnce(bad)
    .mockResolvedValue(valid);
  expect((await exportFactory(factory, true, signal())).blueprint).toBe(valid);
});

it('preserves the direction of a horizontal main bus and respects an explicitly reversed bus', () => {
  const horizontal: ExportedFactory = { ...factory, style: 'MAIN_BUS',
    plan: { ...factory.plan, logistics: { busDirection: 'HORIZONTAL' } } };
  expect(smeltingCandidates(horizontal).map(({ plan }) => plan.smelting))
    .toEqual(['CENTRE_WEST', 'CENTRE_NORTH', 'CENTRE_SOUTH']);
  expect(smeltingCandidates({ ...horizontal, plan: { ...horizontal.plan, smelting: 'CENTRE_EAST' } })).toEqual([]);
});

it.each([
  { ...factory, part: 'WITHOUT_SMELTING' as const },
  { ...factory, part: 'SMELTING' as const },
  { ...factory, style: 'CITY_BLOCKS' as const },
  { ...factory, plan: { ...factory.plan, smelting: 'SEPARATE' as const } },
])('does not reorient partial, separate or city exports: $part $style', async (chosen) => {
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValue(good);
  expect(await exportFactory(chosen, true, signal())).toEqual({ factory: chosen, blueprint: good });
  expect(request).toHaveBeenCalledTimes(1);
});

it('does not do extra work when there are no furnaces', async () => {
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValue(good);
  expect(await exportFactory(factory, false, signal())).toEqual({ factory, blueprint: good });
  expect(request).toHaveBeenCalledTimes(1);
});

it('cancels the whole search if settings change or the export closes', async () => {
  const controller = new AbortController();
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(good).mockImplementationOnce(async () => {
    controller.abort();
    return sized('old result', 30);
  });
  await expect(exportFactory(factory, true, controller.signal)).rejects.toMatchObject({ name: 'AbortError' });
  expect(request).toHaveBeenCalledTimes(2);
  expect(request.mock.calls[1]?.[1]).toBe(controller.signal);
});

it('keeps the integrated nuclear plant instead of choosing a smaller candidate without it', async () => {
  const powered: ExportedFactory = { ...factory, includePower: true,
    plan: { ...factory.plan, power: { sourceId: 'nuclear', coverFactory: true, extraMegawatts: 0, groupedReactors: true } } };
  const withPlant = { ...good, content: { ...good.content, others: [
    { name: 'nuclear-reactor', count: 1 }, { name: 'heat-exchanger', count: 4 }, { name: 'steam-turbine', count: 8 },
  ] } };
  vi.spyOn(blueprintApi, 'export').mockResolvedValueOnce(withPlant).mockResolvedValue(sized('no plant', 30));
  expect((await exportFactory(powered, true, signal())).blueprint).toBe(withPlant);
});
