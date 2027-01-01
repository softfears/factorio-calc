import { beforeEach, describe, expect, it, vi } from 'vitest';
import { layoutApi } from '../../services/api';
import type { FactoryLayout, LayoutAnalysis } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { PARTS_LINE, PARTS_STOCK } from '../../utils/groups';
import { emptyPlan } from '../../utils/plan';
import { generate } from './generateFactory';

const plan = (itemId: string, change: Partial<ProductionPlan> = {}): ProductionPlan => ({
  ...emptyPlan('test'),
  targets: [{ itemId, amount: 1, unit: 'PER_MINUTE' }],
  ...change,
});
const power = { coverFactory: true, extraMegawatts: 5 } as ProductionPlan['power'];

/** The backend draws one element for each plan and leaves the amounts alone. */
describe('drawing a factory', () => {
  const drawnPlans: ProductionPlan[] = [];
  const fitted: FactoryLayout[] = [];
  beforeEach(() => {
    drawnPlans.length = 0;
    fitted.length = 0;
    vi.spyOn(layoutApi, 'generate').mockImplementation((wanted) => {
      drawnPlans.push(wanted);
      return Promise.resolve({ nodes: [{ id: wanted.targets[0]?.itemId ?? '', type: 'SINK', x: 0, y: 0 }], edges: [] });
    });
    vi.spyOn(layoutApi, 'optimize').mockImplementation((_, layout) => {
      fitted.push(layout);
      return Promise.resolve({ layout, addedNodeIds: [], conflicts: [] });
    });
    vi.spyOn(layoutApi, 'analyze').mockResolvedValue({ peakElectricWatts: 2e6 } as LayoutAnalysis);
  });

  it('upgrades a legacy nuclear fuel cycle only when a new layout is generated', async () => {
    const legacy = { sourceId: 'nuclear', coverFactory: true, extraMegawatts: 5, groupedReactors: true, kovarexEnrichment: false };
    const previous = plan('gear', { power: legacy });
    await generate({ plan: previous, arrangement: 'CHAIN', name: '' });
    expect(previous.power?.kovarexEnrichment).toBe(false);
    expect(drawnPlans.at(-1)?.power?.kovarexEnrichment).toBeUndefined();
  });

  it('lets the power plant of the factory supply its line of parts as well', async () => {
    const { drawn, line } = await generate({ plan: plan('gear', { power }), arrangement: 'CHAIN', name: '', line: [plan('belt'), plan('pipe')] });
    expect(drawn.nodes[0]?.id).toBe('gear');
    expect(line.map((section) => section.drawn.nodes[0]?.id)).toEqual(['belt', 'pipe']);
    expect(drawnPlans.at(-1)?.power?.extraMegawatts).toBe(9);
  });

  it('asks for no demand of the line when the plant covers only itself', async () => {
    await generate({ plan: plan('gear', { power: { ...power, coverFactory: false } as ProductionPlan['power'] }), arrangement: 'CHAIN', name: '', line: [plan('belt')] });
    expect(layoutApi.analyze).not.toHaveBeenCalled();
    expect(drawnPlans.at(-1)?.power?.extraMegawatts).toBe(5);
  });

  it('tells the backend which elements are a line or a block of parts, but keeps the marks out of the drawing', async () => {
    const { drawn } = await generate({ plan: plan('gear', { smelting: 'SEPARATE' }), arrangement: 'CHAIN', name: '', isPartsBlock: true, line: [plan('belt')] });
    const marks = fitted.map(({ groups }) => groups?.[0]?.id ?? '');
    expect(marks.some((id) => id.startsWith(PARTS_LINE))).toBe(true);
    expect(marks.some((id) => id.startsWith(PARTS_STOCK))).toBe(true);
    expect(drawn.groups).toBeUndefined();
    expect(drawnPlans.at(-1)?.smelting).toBe('INCLUDED');
  });
});
