import { useEffect, useRef, useState } from 'react';
import { useProjectStore } from '../../stores/projectStore';
import type { LaboratoryPlace } from '../../types/plan';
import { historyKey, NO_HISTORY, remember, stepBack, stepForward, type History } from '../../utils/history';

type Place = LaboratoryPlace | undefined;

/** Fields where the browser has an undo of its own. */
const isTyping = (target: EventTarget | null) =>
  target instanceof HTMLElement && target.closest('textarea, input:not([type=checkbox], [type=radio], [type=range])') !== null;

/** Places of the laboratories chosen since the window was opened, with Ctrl+Z and Ctrl+Y to move between them. */
export function useLaboratoryPlace(isActive: boolean, onChange: () => void) {
  const { plan, updatePlan } = useProjectStore();
  const place: Place = plan.laboratoryPlace;
  const [history, setHistory] = useState<History<Place>>(NO_HISTORY);
  /** Grows with every step, so that a block still shown where it was dropped jumps back. */
  const [steps, setSteps] = useState(0);
  const show = (next: Place) => {
    updatePlan({ laboratoryPlace: next });
    onChange();
  };
  const go = (step: typeof stepBack) => () => {
    const taken = step(history, place);
    if (!taken) return;
    setHistory(taken.history);
    setSteps(steps + 1);
    show(taken.value);
  };
  const undo = go(stepBack);
  const redo = go(stepForward);

  const latest = useRef({ undo, redo });
  useEffect(() => {
    latest.current = { undo, redo };
  });
  useEffect(() => {
    if (!isActive) return;
    const onKeyDown = (event: KeyboardEvent) => {
      const step = historyKey(event);
      if (!step || isTyping(event.target)) return;
      event.preventDefault();
      latest.current[step]();
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [isActive]);

  return {
    move: (next: LaboratoryPlace) => {
      setHistory(remember(history, place));
      show(next);
    },
    undo,
    redo,
    canUndo: history.past.length > 0,
    canRedo: history.future.length > 0,
    steps,
  };
}
