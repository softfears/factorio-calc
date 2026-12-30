import { describe, expect, it } from 'vitest';
import type { FactoryLayout, LayoutAnalysis } from '../types/layout';
import { optimizationReport } from './optimizationReport';

const drawing = (counts: Record<string, number>, lines = 1): FactoryLayout => ({
  nodes: Object.entries(counts).map(([id, machineCount]) => ({ id, type: 'MACHINES', recipeId: id.split('#')[0], machineCount, x: 0, y: 0 })),
  edges: [{ id: 'e', source: 'plate', target: 'gear', itemId: 'plate', lines }],
});

const analysis = (peakElectricWatts: number, ...delivered: number[]): LayoutAnalysis => ({
  nodes: [],
  edges: [],
  targets: delivered.map((amount, at) => ({ nodeId: `t${at}`, itemId: 'gear', demanded: 1, delivered: amount })),
  bottlenecks: [],
  violations: [],
  averageElectricWatts: 0,
  peakElectricWatts,
  inserterWatts: 0,
  generatedWatts: 0,
  accumulators: 0,
  machines: 0,
});

describe('report of an optimization', () => {
  it('shows what was taken away next to what was added, even when the total grows', () => {
    const report = optimizationReport(
      { layout: drawing({ plate: 4, 'plate#2': 2, gear: 10, pack: 3 }), analysis: analysis(100, 1, 0.5) },
      { layout: drawing({ plate: 20, 'plate#2': 6, gear: 5, pack: 3, ore: 2 }, 3), analysis: analysis(150, 1, 1) },
      [{ path: 'gear', message: 'Za mało' }],
    );
    expect(report.added).toEqual([
      { recipeId: 'plate', before: 6, after: 26 },
      { recipeId: 'ore', before: 0, after: 2 },
    ]);
    expect(report.removed).toEqual([{ recipeId: 'gear', before: 10, after: 5 }]);
    expect(report).toMatchObject({
      machines: { before: 19, after: 36 },
      lines: { before: 1, after: 3 },
      peakWatts: { before: 100, after: 150 },
      targets: { before: 1, after: 2, total: 2 },
      conflicts: ['Za mało'],
    });
  });
});
