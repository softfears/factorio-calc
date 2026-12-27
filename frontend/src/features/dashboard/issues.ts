import type { CalculationResult, Severity } from '../../types/calculation';

export type IssueKind = 'INSERTERS' | 'LOOP_BROKEN' | 'SURPLUS' | 'BELTS' | 'PIPES' | 'LOOP_START' | 'NO_RESERVE';

/** One problem of the plan with everything it concerns, so that the same advice is given once. */
export interface Issue {
  kind: IssueKind;
  severity: Severity;
  /** Recipes for INSERTERS and NO_RESERVE, items for the rest. */
  elements: { id: string; load: number }[];
}

const SEVERITIES: Record<IssueKind, Severity> = {
  INSERTERS: 'CRITICAL',
  LOOP_BROKEN: 'CRITICAL',
  SURPLUS: 'WARNING',
  BELTS: 'WARNING',
  PIPES: 'WARNING',
  LOOP_START: 'INFO',
  NO_RESERVE: 'INFO',
};

/** Groups the findings of the backend by advice, the most serious first. */
export function issuesOf({ bottlenecks, items, cycles }: CalculationResult): Issue[] {
  const found = (type: string) =>
    bottlenecks.filter((entry) => entry.type === type).map(({ elementId, load }) => ({ id: elementId, load }));
  const elements: Record<IssueKind, Issue['elements']> = {
    INSERTERS: found('INSERTER'),
    LOOP_BROKEN: cycles.flatMap(({ importedItem }) => (importedItem ? [{ id: importedItem, load: 0 }] : [])),
    SURPLUS: items.filter((item) => item.surplus > 0).map((item) => ({ id: item.itemId, load: item.surplus })),
    BELTS: found('BELT'),
    PIPES: found('PIPE'),
    LOOP_START: [...new Set(cycles.filter((cycle) => cycle.sustainable).flatMap((cycle) => cycle.itemIds))].map(
      (id) => ({ id, load: 0 }),
    ),
    NO_RESERVE: found('MACHINE'),
  };
  return (Object.keys(SEVERITIES) as IssueKind[])
    .filter((kind) => elements[kind].length > 0)
    .map((kind) => ({
      kind,
      severity: SEVERITIES[kind],
      elements: elements[kind].sort((a, b) => b.load - a.load),
    }));
}
