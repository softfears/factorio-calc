import { beforeEach, describe, expect, it, vi } from 'vitest';

const KEY = 'factory-planner.project';
const target = (itemId: string) => ({ itemId, amount: 5, unit: 'PER_MINUTE' as const });

function memoryStorage(): Storage {
  const entries = new Map<string, string>();
  return {
    get length() {
      return entries.size;
    },
    key: (position) => [...entries.keys()][position] ?? null,
    getItem: (key) => entries.get(key) ?? null,
    setItem: (key, value) => void entries.set(key, value),
    removeItem: (key) => void entries.delete(key),
    clear: () => entries.clear(),
  };
}

/** Loads the page; a new visit gets a tab without any memory. */
async function visit({ reload = false } = {}) {
  if (!reload) vi.stubGlobal('sessionStorage', memoryStorage());
  vi.resetModules();
  const { useProjectStore } = await import('./projectStore');
  const { listDrafts, useStorageStatus } = await import('./projectStorage');
  return { store: useProjectStore.getState, listDrafts, status: useStorageStatus.getState };
}

describe('project between visits', () => {
  beforeEach(() => vi.stubGlobal('localStorage', memoryStorage()));

  it('survives a reload, but a newly opened page is empty', async () => {
    const first = await visit();
    first.store().updatePlan({ targets: [target('coal')] });
    expect((await visit({ reload: true })).store().plan.targets).toHaveLength(1);
    expect((await visit()).store()).toMatchObject({ plan: { targets: [] }, dirty: false });
  });

  it('keeps working when the project no longer fits in the browser', async () => {
    const { store, status } = await visit();
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    vi.spyOn(sessionStorage, 'setItem').mockImplementation((key) => {
      if (key === KEY) throw new DOMException('Full', 'QuotaExceededError');
    });
    expect(() => store().updatePlan({ targets: [target('coal')] })).not.toThrow();
    expect(store().plan.targets).toHaveLength(1);
    expect(warn).toHaveBeenCalled();
    expect(status().unsafe).toBe(true);
    warn.mockRestore();
  });

  it('gives unsaved work back once', async () => {
    (await visit()).store().updatePlan({ targets: [target('coal')] });
    const { store, listDrafts } = await visit();
    const [draft] = listDrafts();
    if (!draft) throw new Error('No draft');
    store().resume(draft);
    expect(store()).toMatchObject({ plan: { targets: [{ itemId: 'coal' }] }, dirty: true });
    expect(listDrafts()).toEqual([]);
    expect((await visit()).listDrafts()).toHaveLength(1);
  });

  it('leaves no draft of saved, abandoned or empty work', async () => {
    const { store } = await visit();
    store().setRateUnit('PER_SECOND');
    expect((await visit()).listDrafts()).toEqual([]);
    const second = await visit();
    second.store().updatePlan({ targets: [target('coal')] });
    second.store().startNew('test');
    expect((await visit()).listDrafts()).toEqual([]);
  });

  it('keeps work left by the version that opened it on every visit', async () => {
    const { plan } = (await visit()).store();
    const state = { name: 'Stara', dirty: true, settings: { rateUnit: 'PER_MINUTE' }, plan: { ...plan, targets: [target('coal')] } };
    localStorage.setItem(KEY, JSON.stringify({ state, version: 1 }));
    const { store, listDrafts } = await visit();
    expect(store().plan.targets).toEqual([]);
    expect(listDrafts()).toMatchObject([{ state: { name: 'Stara', otherFactories: [] } }]);
    expect(localStorage.getItem(KEY)).toBeNull();
  });

  it('remembers a limited number of drafts, the newest first', async () => {
    vi.useFakeTimers();
    for (let day = 1; day <= 12; day += 1) {
      vi.setSystemTime(new Date(2026, 0, day));
      const { store } = await visit();
      store().describe(`Dzień ${day}`, '');
      store().updatePlan({ targets: [target('coal')] });
    }
    vi.useRealTimers();
    const names = (await visit()).listDrafts().map(({ state }) => state.name);
    expect(names).toHaveLength(10);
    expect(names[0]).toBe('Dzień 12');
  });
});

it('does not delete the old project when its migration cannot be written', async () => {
  vi.stubGlobal('localStorage', memoryStorage());
  const { plan } = (await visit()).store();
  const original = JSON.stringify({ state: { name: 'Stara', dirty: true, settings: { rateUnit: 'PER_MINUTE' }, plan: { ...plan, targets: [target('coal')] } }, version: 1 });
  localStorage.setItem(KEY, original);
  vi.spyOn(localStorage, 'setItem').mockImplementation(() => { throw new DOMException('Full', 'QuotaExceededError'); });
  const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
  const { status } = await visit();
  expect(localStorage.getItem(KEY)).toBe(original);
  expect(status().unsafe).toBe(true);
  warn.mockRestore();
});
