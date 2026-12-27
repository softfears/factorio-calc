import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import type { FactoryLayout } from '../types/layout';
import type { ProductionPlan, RateUnit } from '../types/plan';
import type { Project, ProjectContent } from '../types/project';
import { emptyPlan } from '../utils/plan';

const HISTORY_LIMIT = 50;
export const NEW_PROJECT_NAME = 'Nowa fabryka';

interface ProjectState extends ProjectContent {
  /** `undefined` until the project is saved for the first time. */
  projectId?: string;
  version?: number;
  dirty: boolean;
  undoStack: (FactoryLayout | undefined)[];
  redoStack: (FactoryLayout | undefined)[];

  startNew: (datasetId: string) => void;
  open: (project: Project) => void;
  /** Takes over the version after a save. Edits made while the save was running stay unsaved. */
  markSaved: (project: Project, sent: ProjectContent) => void;
  /** The project no longer exists on the server; keeps the content as a new one. */
  detach: () => void;
  describe: (name: string, description: string) => void;
  updatePlan: (change: Partial<ProductionPlan>) => void;
  changeDataset: (plan: ProductionPlan) => void;
  setRateUnit: (rateUnit: RateUnit) => void;
  /** Replaces the drawn factory; the previous one can be brought back with `undo`. */
  setLayout: (layout: FactoryLayout | undefined) => void;
  undo: () => void;
  redo: () => void;
}

const NO_HISTORY = { undoStack: [], redoStack: [] };

function fresh(datasetId: string) {
  return {
    projectId: undefined,
    version: undefined,
    name: NEW_PROJECT_NAME,
    description: '',
    plan: emptyPlan(datasetId),
    layout: undefined,
    settings: { rateUnit: 'PER_MINUTE' as const },
    dirty: false,
    ...NO_HISTORY,
  };
}

export function contentOf(state: ProjectContent): ProjectContent {
  const { name, description, plan, layout, settings } = state;
  return { name, description, plan, layout, settings };
}

export const useProjectStore = create<ProjectState>()(
  persist(
    (set) => ({
      ...fresh(''),

      startNew: (datasetId) => set(fresh(datasetId)),

      open: (project) =>
        set({
          projectId: project.id,
          version: project.version,
          name: project.name,
          description: project.description ?? '',
          plan: project.plan,
          layout: project.layout,
          settings: project.settings,
          dirty: false,
          ...NO_HISTORY,
        }),

      markSaved: (project, sent) =>
        set((state) => ({
          projectId: project.id,
          version: project.version,
          dirty:
            state.name !== sent.name ||
            state.description !== sent.description ||
            state.plan !== sent.plan ||
            state.layout !== sent.layout ||
            state.settings !== sent.settings,
        })),

      detach: () => set({ projectId: undefined, version: undefined, dirty: true }),

      describe: (name, description) => set({ name, description, dirty: true }),

      updatePlan: (change) => set((state) => ({ plan: { ...state.plan, ...change }, dirty: true })),

      changeDataset: (plan) => set({ plan, layout: undefined, dirty: true, ...NO_HISTORY }),

      setRateUnit: (rateUnit) => set({ settings: { rateUnit }, dirty: true }),

      setLayout: (layout) =>
        set((state) => ({
          layout,
          dirty: true,
          undoStack: [...state.undoStack, state.layout].slice(-HISTORY_LIMIT),
          redoStack: [],
        })),

      undo: () =>
        set((state) =>
          state.undoStack.length === 0
            ? state
            : {
                layout: state.undoStack.at(-1),
                undoStack: state.undoStack.slice(0, -1),
                redoStack: [...state.redoStack, state.layout],
                dirty: true,
              },
        ),

      redo: () =>
        set((state) =>
          state.redoStack.length === 0
            ? state
            : {
                layout: state.redoStack.at(-1),
                redoStack: state.redoStack.slice(0, -1),
                undoStack: [...state.undoStack, state.layout],
                dirty: true,
              },
        ),
    }),
    {
      name: 'factory-planner.project',
      version: 1,
      /** Unsaved work survives a reload; the undo history does not. */
      partialize: ({ projectId, version, dirty, name, description, plan, layout, settings }) => ({
        projectId,
        version,
        dirty,
        name,
        description,
        plan,
        layout,
        settings,
      }),
    },
  ),
);
