import type { PersistStorage, StorageValue } from 'zustand/middleware';
import type { ProjectContent } from '../types/project';

export type SavedState = ProjectContent & { projectId: string | undefined; version: number | undefined; dirty: boolean };

/** Work that was never saved as a project, left by an earlier visit. */
export interface Draft {
  id: string;
  startedAt: string;
  state: SavedState;
}

const TAB_KEY = 'factory-planner.tab';
const DRAFT_PREFIX = 'factory-planner.draft.';
/** The newest drafts stay, older ones make room for them. */
const DRAFT_LIMIT = 10;

/** Browsers that block site data throw on the first touch; the app then works without memory. */
const isAvailable = (() => {
  try {
    return Boolean(sessionStorage) && Boolean(localStorage);
  } catch {
    return false;
  }
})();

/** Starts with the time, so that ids sort from the oldest. */
const newId = () => `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;

function tabId(): string {
  const id = sessionStorage.getItem(TAB_KEY) ?? newId();
  sessionStorage.setItem(TAB_KEY, id);
  return id;
}

/** Ids of all drafts, the newest first. */
const draftIds = () =>
  Array.from({ length: localStorage.length }, (_, position) => localStorage.key(position) ?? '')
    .filter((key) => key.startsWith(DRAFT_PREFIX))
    .map((key) => key.slice(DRAFT_PREFIX.length))
    .sort((a, b) => parseInt(b, 10) - parseInt(a, 10));

const isUnsavedWork = ({ dirty, plan, layout, otherFactories = [] }: SavedState) =>
  dirty && (plan.targets.length > 0 || plan.power !== undefined || (layout?.nodes.length ?? 0) > 0 || otherFactories.length > 0);

function writeDraft(id: string, text: string) {
  const others = draftIds().filter((other) => other !== id);
  others.slice(DRAFT_LIMIT - 1).forEach(removeDraft);
  try {
    localStorage.setItem(DRAFT_PREFIX + id, text);
  } catch (error) {
    // The browser gives little room; the tab itself still holds the work.
    console.warn('The draft does not fit in the storage of the browser.', error);
  }
}

export function removeDraft(id: string) {
  if (isAvailable) localStorage.removeItem(DRAFT_PREFIX + id);
}

/** Drafts of other visits, the newest first. */
export function listDrafts(): Draft[] {
  if (!isAvailable) return [];
  const own = tabId();
  return draftIds()
    .filter((id) => id !== own)
    .flatMap((id) => {
      try {
        const { state } = JSON.parse(localStorage.getItem(DRAFT_PREFIX + id) ?? '') as StorageValue<SavedState>;
        // Drafts of the first version had a single factory.
        return [{ id, startedAt: new Date(parseInt(id, 10)).toISOString(), state: { ...state, otherFactories: state.otherFactories ?? [] } }];
      } catch {
        return [];
      }
    });
}

/** Earlier versions kept the open project for all visits; unsaved work from there becomes a draft. */
function adoptOldProject(name: string) {
  const text = localStorage.getItem(name);
  if (text === null) return;
  try {
    if (isUnsavedWork((JSON.parse(text) as StorageValue<SavedState>).state)) localStorage.setItem(DRAFT_PREFIX + newId(), text);
  } catch (error) {
    console.warn('The project of the previous version cannot be read.', error);
  }
  localStorage.removeItem(name);
}

/**
 * The open project lives as long as its browser tab: a reload keeps it, a newly opened page is empty. A copy of unsaved
 * work stays in the browser as a draft, until it is saved or abandoned.
 */
const tabStorage: PersistStorage<SavedState> = {
  getItem: (name) => {
    adoptOldProject(name);
    const text = sessionStorage.getItem(name);
    return text === null ? null : (JSON.parse(text) as StorageValue<SavedState>);
  },
  setItem: (name, value) => {
    const text = JSON.stringify(value);
    if (isUnsavedWork(value.state)) writeDraft(tabId(), text);
    else removeDraft(tabId());
    try {
      sessionStorage.setItem(name, text);
    } catch (error) {
      // The edit itself must not fail; only a reload would lose it.
      console.warn('The project does not fit in the storage of the tab.', error);
    }
  },
  removeItem: (name) => sessionStorage.removeItem(name),
};

export const projectStorage = isAvailable ? tabStorage : undefined;
