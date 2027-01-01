import { afterEach, expect, it, vi } from 'vitest';
import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { emptyPlan } from '../../utils/plan';
import { canOptimizeSmelting, exportFactory } from './optimizeSmelting';

const factory: ExportedFactory = {
  plan: emptyPlan('vanilla-2.1'), layout: { nodes: [], edges: [] }, name: 'Test',
  poles: {}, part: 'ALL', style: 'COMPACT', includePower: false,
};
const good: ExportedBlueprint = {
  text: 'good', ports: [], omissions: [], stocks: [], warnings: [], copies: 1,
  content: { index: 0, width: 90, height: 100, book: [], others: [], drawing: [], warnings: [], machines: [] },
  check: { state: 'FINE', machines: 8, faults: [], faultCount: 0, emptyBeacons: 0 },
};
afterEach(() => vi.restoreAllMocks());

it('requests backend optimization once and keeps the winning settings only for this export', async () => {
  const best: ExportedBlueprint = { ...good, layoutSearch: { smelting: 'CENTRE_WEST', compactness: 'TIGHTEST', tried: 5, skipped: 1 } };
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValue(best);
  const result = await exportFactory(factory, new AbortController().signal);
  expect(request).toHaveBeenCalledTimes(1);
  expect(request.mock.calls[0]?.[0]).toMatchObject({ optimizeLayout: true });
  expect(result.blueprint).toBe(best);
  expect(result.factory.plan).toMatchObject({ smelting: 'CENTRE_WEST', logistics: { compactness: 'TIGHTEST' } });
  expect(result.factory.optimizeLayout).toBeUndefined();
  expect(factory.plan).toEqual(emptyPlan('vanilla-2.1'));
});

it.each([
  { ...factory, part: 'WITHOUT_SMELTING' as const },
  { ...factory, part: 'SMELTING' as const },
  { ...factory, style: 'CITY_BLOCKS' as const },
  { ...factory, plan: { ...factory.plan, smelting: 'SEPARATE' as const } },
])('keeps partial, city and separate exports aligned: $part $style', async (chosen) => {
  const request = vi.spyOn(blueprintApi, 'export').mockResolvedValue(good);
  expect(await exportFactory(chosen, new AbortController().signal)).toEqual({ factory: chosen, blueprint: good });
  expect(request.mock.calls[0]?.[0].optimizeLayout).toBe(false);
});

it('does not advertise a placement preference when reversing the direction is the only alternative', () => {
  expect(canOptimizeSmelting(factory, true)).toBe(true);
  expect(canOptimizeSmelting(factory, false)).toBe(false);
  expect(canOptimizeSmelting({ ...factory, style: 'MAIN_BUS', plan: {
    ...factory.plan, smelting: 'CENTRE_EAST', logistics: { busDirection: 'HORIZONTAL' },
  } }, true)).toBe(false);
});

it('cancels the request instead of exposing an old result', async () => {
  const controller = new AbortController();
  const request = vi.spyOn(blueprintApi, 'export').mockImplementationOnce(async () => {
    controller.abort();
    return good;
  });
  await expect(exportFactory(factory, controller.signal)).rejects.toMatchObject({ name: 'AbortError' });
  expect(request.mock.calls[0]?.[1]).toBe(controller.signal);
});
