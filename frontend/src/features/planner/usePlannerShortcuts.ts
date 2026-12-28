import { useEffect, useRef } from 'react';
import { historyKey } from '../../utils/history';

const isTyping = (target: EventTarget | null) =>
  (target instanceof HTMLElement && target.closest('input, textarea, select, dialog') !== null) ||
  document.querySelector('dialog[open]') !== null;

interface Shortcuts {
  undo: () => void;
  redo: () => void;
  selectAll: () => void;
  complete: () => void;
}

export function usePlannerShortcuts(shortcuts: Shortcuts): void {
  const latest = useRef(shortcuts);
  useEffect(() => {
    latest.current = shortcuts;
  });
  useEffect(() => {
    const actionFor = (event: KeyboardEvent) => {
      const key = event.key.toLowerCase();
      const { undo, redo, selectAll, complete } = latest.current;
      if (!(event.ctrlKey || event.metaKey)) return key === 'a' && !event.altKey && !event.repeat ? complete : undefined;
      const step = historyKey(event);
      if (step) return step === 'undo' ? undo : redo;
      return key === 'a' ? selectAll : undefined;
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (isTyping(event.target)) return;
      const action = actionFor(event);
      if (!action) return;
      event.preventDefault();
      action();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);
}
