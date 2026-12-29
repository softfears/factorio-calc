import { create } from 'zustand';
import { createJSONStorage, persist } from 'zustand/middleware';

interface OwnedState {
  /** How many of each part the player has in the game. Apart from the project, because it changes no factory. */
  owned: Record<string, number>;
  setOwned: (itemId: string, count: number | undefined) => void;
}

export const useOwnedStore = create<OwnedState>()(
  persist(
    (set) => ({
      owned: {},
      setOwned: (itemId, count) =>
        set(({ owned }) => ({ owned: count === undefined ? Object.fromEntries(Object.entries(owned).filter(([id]) => id !== itemId)) : { ...owned, [itemId]: count } })),
    }),
    { name: 'factory-planner.owned', storage: createJSONStorage(() => localStorage) },
  ),
);
