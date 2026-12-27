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
    store().markSaved(saved(0), contentOf(store()));
    expect(store()).toMatchObject({ dirty: false, projectId: 'p1', version: 0 });
  });

  it('keeps edits made while the save was running unsaved', () => {
    const sent = contentOf(store());
    store().updatePlan({ includeFuel: false });
    store().markSaved(saved(3), sent);
    expect(store()).toMatchObject({ dirty: true, version: 3 });
  });

  it('starts a new project without a trace of the previous one', () => {
    store().open({ ...saved(2), layout: layout('a') });
    store().startNew('test');
    expect(store()).toMatchObject({ projectId: undefined, version: undefined, layout: undefined, dirty: false });
  });
});
