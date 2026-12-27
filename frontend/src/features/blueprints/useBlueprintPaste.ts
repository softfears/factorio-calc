import { useEffect, useRef } from 'react';
import { looksLikeBlueprint } from '../../utils/blueprintText';

/** Ctrl+V anywhere on the planner, except in a field or an open window. */
export function useBlueprintPaste(onPaste: (text: string) => void): void {
  const latest = useRef(onPaste);
  useEffect(() => {
    latest.current = onPaste;
  });
  useEffect(() => {
    const listener = (event: ClipboardEvent) => {
      const target = event.target instanceof HTMLElement ? event.target : undefined;
      if (target?.closest('input, textarea, select, dialog') || document.querySelector('dialog[open]')) return;
      const text = event.clipboardData?.getData('text') ?? '';
      if (!looksLikeBlueprint(text)) return;
      event.preventDefault();
      latest.current(text);
    };
    window.addEventListener('paste', listener);
    return () => window.removeEventListener('paste', listener);
  }, []);
}
