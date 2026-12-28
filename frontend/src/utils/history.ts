/** Earlier values that can be brought back, and later ones after going back. */
export interface History<T> {
  past: readonly T[];
  future: readonly T[];
}

export const NO_HISTORY: History<never> = { past: [], future: [] };

/** The value is about to be replaced by a new one. */
export const remember = <T>({ past }: History<T>, current: T): History<T> => ({ past: [...past, current], future: [] });

export interface Step<T> {
  value: T;
  history: History<T>;
}

/** `undefined` when there is nothing to go back to. The value itself may be `undefined` too. */
export const stepBack = <T>({ past, future }: History<T>, current: T): Step<T> | undefined =>
  past.length === 0 ? undefined : { value: past[past.length - 1] as T, history: { past: past.slice(0, -1), future: [...future, current] } };

export const stepForward = <T>({ past, future }: History<T>, current: T): Step<T> | undefined =>
  future.length === 0 ? undefined : { value: future[future.length - 1] as T, history: { past: [...past, current], future: future.slice(0, -1) } };

/** What Ctrl+Z, Ctrl+Y and Ctrl+Shift+Z ask for. */
export function historyKey({ key, ctrlKey, metaKey, shiftKey }: Pick<KeyboardEvent, 'key' | 'ctrlKey' | 'metaKey' | 'shiftKey'>): 'undo' | 'redo' | undefined {
  if (!ctrlKey && !metaKey) return undefined;
  const pressed = key.toLowerCase();
  if (pressed === 'y' || (pressed === 'z' && shiftKey)) return 'redo';
  return pressed === 'z' ? 'undo' : undefined;
}
