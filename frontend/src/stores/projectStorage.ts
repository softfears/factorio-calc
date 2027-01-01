import { create } from 'zustand';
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

/** A persistent warning is shown even if a save fails during hydration. */
export const useStorageStatus = create<{ unsafe: boolean }>(() => ({ unsafe: !isAvailable }));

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
  try {
    localStorage.setItem(DRAFT_PREFIX + id, text);
    // Never evict an older draft to make room for a write that might fail.
    others.slice(DRAFT_LIMIT - 1).forEach(removeDraft);
    return true;
  } catch (error) {
    console.warn('The draft does not fit in the storage of the browser.', error);
    return false;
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
  if (text === null) return true;
  try {
    if (isUnsavedWork((JSON.parse(text) as StorageValue<SavedState>).state) && !writeDraft(newId(), text)) return false;
    localStorage.removeItem(name);
    return true;
  } catch (error) {
    console.warn('The project of the previous version cannot be read.', error);
    return false;
  }
}

/**
 * The open project lives as long as its browser tab: a reload keeps it, a newly opened page is empty. A copy of unsaved
 * work stays in the browser as a draft, until it is saved or abandoned.
 */
const tabStorage: PersistStorage<SavedState> = {
  getItem: (name) => {
    try {
      if (!adoptOldProject(name)) useStorageStatus.setState({ unsafe: true });
      const text = sessionStorage.getItem(name);
      return text === null ? null : (JSON.parse(text) as StorageValue<SavedState>);
    } catch (error) {
      useStorageStatus.setState({ unsafe: true });
      console.warn('The stored project could not be opened.', error);
      return null;
    }
  },
  setItem: (name, value) => {
    const text = JSON.stringify(value);
    let sessionSaved = false;
    let draftSaved = false;
    let legacyPending = true;
    try {
      const id = tabId();
      if (isUnsavedWork(value.state)) draftSaved = writeDraft(id, text);
      else {
        removeDraft(id);
        draftSaved = true;
      }
      sessionStorage.setItem(name, text);
      sessionSaved = true;
      legacyPending = localStorage.getItem(name) !== null;
    } catch (error) {
      console.warn('The project does not fit in the storage of the tab.', error);
    }
    useStorageStatus.setState({ unsafe: !sessionSaved || !draftSaved || legacyPending });
  },
  removeItem: (name) => sessionStorage.removeItem(name),
};

/** Keep the original recovery copy until its replacement really exists. */
export function removeResumedDraft(id: string) {
  if (isAvailable && !useStorageStatus.getState().unsafe) removeDraft(id);
}

export const projectStorage = isAvailable ? tabStorage : undefined;
