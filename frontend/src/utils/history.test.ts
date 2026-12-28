import { describe, expect, it } from 'vitest';
import { historyKey, NO_HISTORY, remember, stepBack, stepForward, type History } from './history';

type Place = string | undefined;

describe('history', () => {
  it('goes back to the very first value, even when nothing was chosen then, and forward again', () => {
    const moved: History<Place> = remember(remember<Place>(NO_HISTORY, undefined), 'left');
    const once = stepBack<Place>(moved, 'right');
    expect(once?.value).toBe('left');
    const twice = once && stepBack(once.history, once.value);
    expect(twice).toEqual({ value: undefined, history: { past: [], future: ['right', 'left'] } });
    expect(twice && stepBack(twice.history, twice.value)).toBeUndefined();
    expect(twice && stepForward(twice.history, twice.value)?.value).toBe('left');
  });

  it('forgets what was undone after a new change', () => {
    const back = stepBack(remember<Place>(NO_HISTORY, 'left'), 'right');
    expect(back && stepForward(remember(back.history, back.value), 'top')).toBeUndefined();
  });

  it('knows the usual keys', () => {
    const press = (key: string, shiftKey = false, ctrlKey = true) => historyKey({ key, shiftKey, ctrlKey, metaKey: false });
    expect([press('z'), press('Z', true), press('y'), press('z', false, false), press('a')]).toEqual(['undo', 'redo', 'redo', undefined, undefined]);
  });
});
