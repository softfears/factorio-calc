import { beforeEach, describe, expect, it } from 'vitest';
import type { Project } from '../types/project';
import { contentOf, useProjectStore } from './projectStore';

const store = () => useProjectStore.getState();
const layout = (id: string) => ({ nodes: [{ id, type: 'SINK' as const, itemId: 'coal', x: 0, y: 0 }], edges: [] });
const saved = (version: number): Project => ({
  ...contentOf(store()),
  id: 'p1',
  version,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
});

describe('project store', () => {
  beforeEach(() => store().startNew('test'));

  it('undoes and repeats changes of the drawn factory', () => {
    store().setLayout(layout('a'));
    store().setLayout(layout('b'));
    store().undo();
    expect(store().layout?.nodes[0]?.id).toBe('a');
    store().undo();
    expect(store().layout).toBeUndefined();
    store().redo();
    expect(store().layout?.nodes[0]?.id).toBe('a');
    store().setLayout(layout('c'));
    expect(store().redoStack).toEqual([]);
  });

  it('is clean after a save', () => {
    store().updatePlan({ includeFuel: false });
    expect(store().dirty).toBe(true);
    store().markSaved(saved(0), contentOf(store()), store().workspace);
    expect(store()).toMatchObject({ dirty: false, projectId: 'p1', version: 0 });
  });

  it('keeps edits made while the save was running unsaved', () => {
    const sent = contentOf(store());
    store().updatePlan({ includeFuel: false });
    store().markSaved(saved(3), sent, store().workspace);
    expect(store()).toMatchObject({ dirty: true, version: 3 });
  });

  it('leaves a project opened during a save alone, so that it cannot overwrite the saved one', () => {
    const { workspace } = store();
    const sent = contentOf(store());
    const answer = saved(3);
    store().open({ ...saved(7), id: 'p2' });
    store().markSaved(answer, sent, workspace);
    expect(store()).toMatchObject({ projectId: 'p2', version: 7 });
  });

  it('starts a new project without a trace of the previous one', () => {
    store().open({ ...saved(2), layout: layout('a') });
    store().startNew('test');
    expect(store()).toMatchObject({ projectId: undefined, version: undefined, layout: undefined, dirty: false });
  });

  it('keeps a separate factory with its own history on every planet', () => {
    store().openPlanet('nauvis');
    store().updatePlan({ targets: [{ itemId: 'coal', amount: 1, unit: 'PER_SECOND' }], researchLevels: { mining: 2 } });
    store().setLayout(layout('a'));
    store().openPlanet('vulcanus');
    expect(store()).toMatchObject({ layout: undefined, undoStack: [], plan: { planetId: 'vulcanus', targets: [], researchLevels: { mining: 2 } } });
    store().setLayout(layout('b'));
    store().openPlanet('nauvis');
    expect(store().layout?.nodes[0]?.id).toBe('a');
    expect(store().plan.targets).toHaveLength(1);
    expect(store().otherFactories.map(({ plan }) => plan.planetId)).toEqual(['vulcanus']);
    store().undo();
    expect(store().layout).toBeUndefined();
  });

  it('forgets planets that were only looked at', () => {
    store().openPlanet('nauvis');
    store().openPlanet('gleba');
    store().openPlanet('nauvis');
    expect(store()).toMatchObject({ otherFactories: [], dirty: false });
  });
});

it('undoes a generated layout and its plan as one operation', () => {
  store().startNew('test');
  const previous = store().plan;
  const next = layout('new');
  store().setLayout(next, { targets: [{ itemId: 'coal', amount: 5, unit: 'PER_SECOND' }] });
  expect(store().plan.targets).toHaveLength(1);
  store().undo();
  expect(store().layout).toBeUndefined();
  expect(store().plan).toBe(previous);
  store().redo();
  expect(store().layout).toBe(next);
  expect(store().plan.targets).toHaveLength(1);
});
