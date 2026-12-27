import { useEffect, useRef } from 'react';

interface ClipboardHandlers {
  /** Text of the selection, or `undefined` when nothing is selected. */
  onCopy: () => string | undefined;
  onCut: () => void;
  /** Returns whether the text was a piece of a drawing. */
  onPaste: (text: string) => boolean;
}

const isElsewhere = (event: ClipboardEvent) =>
  (event.target instanceof HTMLElement && event.target.closest('input, textarea, select, dialog') !== null) ||
  document.querySelector('dialog[open]') !== null ||
  (event.type !== 'paste' && window.getSelection()?.isCollapsed === false);

/** Ctrl+C, Ctrl+X and Ctrl+V of drawn elements. Blueprints from the game are handled separately. */
export function usePlannerClipboard(handlers: ClipboardHandlers): void {
  const latest = useRef(handlers);
  useEffect(() => {
    latest.current = handlers;
  });
  useEffect(() => {
    const copy = (event: ClipboardEvent) => {
      if (isElsewhere(event)) return;
      const text = latest.current.onCopy();
      if (text === undefined) return;
      event.preventDefault();
      event.clipboardData?.setData('text/plain', text);
      if (event.type === 'cut') latest.current.onCut();
    };
    const paste = (event: ClipboardEvent) => {
      if (isElsewhere(event)) return;
      if (latest.current.onPaste(event.clipboardData?.getData('text') ?? '')) event.preventDefault();
    };
    window.addEventListener('copy', copy);
    window.addEventListener('cut', copy);
    window.addEventListener('paste', paste);
    return () => {
      window.removeEventListener('copy', copy);
      window.removeEventListener('cut', copy);
      window.removeEventListener('paste', paste);
    };
  }, []);
}
