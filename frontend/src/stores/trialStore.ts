import { create } from 'zustand';
import type { Supply } from '../types/trial';

interface Trial {
  id: string;
  /** The blueprint that is tried. */
  text: string;
  supply: Supply;
}

interface TrialState {
  /** The last one. It goes on when the dialog is closed, because a large factory takes several minutes. */
  trial?: Trial;
  remember: (trial: Trial | undefined) => void;
}

export const useTrialStore = create<TrialState>()((set) => ({ remember: (trial) => set({ trial }) }));
