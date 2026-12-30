import { create } from 'zustand';
import type { RepairChanges, RepairStatus } from '../types/repair';
import type { Supply } from '../types/trial';

interface Repair {
  id: string;
  /** The factory with all its choices, to notice that it is another one by now. */
  factory: string;
  supply: Supply;
  /** What the plan had before, for the way back. */
  before: RepairChanges;
  /** The end of it, once the blueprint has taken the place of the old one. */
  finished?: RepairStatus;
}

interface RepairState {
  /** The last one. It goes on when the dialog is closed. */
  repair?: Repair;
  remember: (repair: Repair | undefined) => void;
}

export const useRepairStore = create<RepairState>()((set) => ({ remember: (repair) => set({ repair }) }));
