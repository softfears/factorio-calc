import { compareSmelting } from './SmeltingComparison';
import { afterEach, expect, it, vi } from 'vitest';
import { blueprintApi } from '../../services/api';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { emptyPlan } from '../../utils/plan';
import { buildFactory } from './buildFactory';

const factory: ExportedFactory = {
  plan: emptyPlan('vanilla-2.1'), layout: { nodes: [], edges: [] }, name: 'Test', poles: {}, part: 'ALL', style: 'COMPACT',
};
const good: ExportedBlueprint = {
  text: 'good', ports: [], omissions: [], stocks: [], warnings: [], copies: 1,
  content: { index: 0, width: 1, height: 1, book: [], machines: [], others: [], drawing: [], warnings: [] },
  check: { state: 'FINE', machines: 5, faults: [], faultCount: 0, emptyBeacons: 0 },
};
const bad: ExportedBlueprint = { ...good, text: 'bad', check: { ...good.check, state: 'FAULTY', faultCount: 1 } };
afterEach(() => { vi.restoreAllMocks(); });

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
  expect(request.mock.calls[1]?.[0].logistics.compactness).toBe('NORMAL');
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
