import { create } from 'zustand';
import { persist } from 'zustand/middleware';
import type { FactoryLayout } from '../types/layout';
import type { ProductionPlan, RateUnit } from '../types/plan';
import type { BaseReference, PlanetFactory, Project, ProjectContent } from '../types/project';
import { emptyPlan, hasGoals, planOnPlanet } from '../utils/plan';
import { projectStorage, removeResumedDraft, type Draft, type SavedState } from './projectStorage';

const HISTORY_LIMIT = 50;
export const NEW_PROJECT_NAME = 'Nowa fabryka';

interface History {
  undoStack: PlanetFactory[];
  redoStack: PlanetFactory[];
}

/** The open factory is in `plan` and `layout`, those on other planets wait in `otherFactories`. */
interface ProjectState extends ProjectContent, History {
  /** `undefined` until the project is saved for the first time. */
  projectId?: string;
  version?: number;
  dirty: boolean;
  /** Another object whenever another project takes the place of the open one, so that late answers do not land in it. */
  workspace: object;
  /** History of the factories that are not open, by planet. */
  otherHistories: Map<string | undefined, History>;

  startNew: (datasetId: string) => void;
  open: (project: Project) => void;
  /** Continues unsaved work of an earlier visit, which stops being a draft of its own. */
  resume: (draft: Draft) => void;
  /** Puts a project without any content on the planet where new factories start. */
  settle: (planetId: string | undefined) => void;
  /** Shows the factory of another planet, or an empty one with the same preferences. */
  openPlanet: (planetId: string | undefined) => void;
  /**
   * Takes over the version after a save. Edits made while the save was running stay unsaved, and a project opened in the
   * meantime is left alone.
   */
  markSaved: (project: Project, sent: ProjectContent, workspace: object) => void;
  /** The project no longer exists on the server; keeps the content as a new one. */
  detach: () => void;
  describe: (name: string, description: string) => void;
  updatePlan: (change: Partial<ProductionPlan>) => void;
  changeDataset: (plan: ProductionPlan) => void;
  setRateUnit: (rateUnit: RateUnit) => void;
  /** The factory of an uploaded world that this project extends. */
  setBase: (base: BaseReference | undefined) => void;
  /** Replaces the drawn factory; the previous one can be brought back with `undo`. */
  setLayout: (layout: FactoryLayout | undefined, change?: Partial<ProductionPlan>) => void;
  undo: () => void;
  redo: () => void;
}

const snapshot = ({ plan, layout }: PlanetFactory): PlanetFactory => ({ plan, layout });

const NO_HISTORY: History = { undoStack: [], redoStack: [] };
const freshHistory = () => ({ ...NO_HISTORY, otherHistories: new Map<string | undefined, History>(), workspace: {} });

/** A planet that was only looked at leaves nothing in the project. */
const hasContent = ({ plan, layout }: PlanetFactory) => hasGoals(plan) || (layout?.nodes.length ?? 0) > 0 || plan.power !== undefined;

function fresh(datasetId: string) {
  return {
    projectId: undefined,
    version: undefined,
    name: NEW_PROJECT_NAME,
    description: '',
    plan: emptyPlan(datasetId),
    layout: undefined,
    otherFactories: [],
    settings: { rateUnit: 'PER_MINUTE' as const },
    dirty: false,
    ...freshHistory(),
  };
}

export function contentOf(state: ProjectContent): ProjectContent {
  const { name, description, plan, layout, otherFactories, settings } = state;
  return { name, description, plan, layout, otherFactories, settings };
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
          otherFactories: project.otherFactories,
          settings: project.settings,
          dirty: false,
          ...freshHistory(),
        }),

      resume: ({ id, state }) => {
        set({ ...state, ...freshHistory() });
        removeResumedDraft(id);
      },

      settle: (planetId) =>
        set((state) => {
          const isNew = state.projectId === undefined && state.otherFactories.length === 0 && !hasContent(state);
          return isNew && state.plan.planetId === undefined && planetId !== undefined
            ? { plan: { ...state.plan, planetId } }
            : state;
        }),

      openPlanet: (planetId) =>
        set((state) => {
          const { plan, layout, undoStack, redoStack } = state;
          if (plan.planetId === planetId) return state;
          const open = { plan, layout };
          const next = state.otherFactories.find((factory) => factory.plan.planetId === planetId);
          const rest = state.otherFactories.filter((factory) => factory !== next);
          return {
            plan: next?.plan ?? planOnPlanet(plan, planetId),
            layout: next?.layout,
            otherFactories: hasContent(open) ? [...rest, open] : rest,
            ...(state.otherHistories.get(planetId) ?? NO_HISTORY),
            otherHistories: new Map(state.otherHistories).set(plan.planetId, { undoStack, redoStack }),
          };
        }),

      markSaved: (project, sent, workspace) =>
        set((state) =>
          state.workspace !== workspace
            ? state
            : {
                projectId: project.id,
                version: project.version,
                dirty:
                  state.name !== sent.name ||
                  state.description !== sent.description ||
                  state.plan !== sent.plan ||
                  state.layout !== sent.layout ||
                  state.otherFactories !== sent.otherFactories ||
                  state.settings !== sent.settings,
              },
        ),

      detach: () => set({ projectId: undefined, version: undefined, dirty: true }),

      describe: (name, description) => set({ name, description, dirty: true }),

      updatePlan: (change) => set((state) => ({
        plan: { ...state.plan, ...change },
        dirty: true,
        undoStack: [...state.undoStack, snapshot(state)].slice(-HISTORY_LIMIT),
        redoStack: [],
      })),

      changeDataset: (plan) => set({ plan, layout: undefined, otherFactories: [], dirty: true, ...freshHistory() }),

      setRateUnit: (rateUnit) => set((state) => ({ settings: { ...state.settings, rateUnit }, dirty: true })),

      setBase: (base) => set((state) => ({ settings: { ...state.settings, base }, dirty: true })),

      setLayout: (layout, change) =>
        set((state) => ({
          layout,
          plan: change ? { ...state.plan, ...change } : state.plan,
          dirty: true,
          undoStack: [...state.undoStack, snapshot(state)].slice(-HISTORY_LIMIT),
          redoStack: [],
        })),

      undo: () =>
        set((state) =>
          state.undoStack.length === 0
            ? state
            : {
                ...state.undoStack.at(-1),
                undoStack: state.undoStack.slice(0, -1),
                redoStack: [...state.redoStack, snapshot(state)],
                dirty: true,
              },
        ),

      redo: () =>
        set((state) =>
          state.redoStack.length === 0
            ? state
            : {
                ...state.redoStack.at(-1),
                redoStack: state.redoStack.slice(0, -1),
                undoStack: [...state.undoStack, snapshot(state)],
                dirty: true,
              },
        ),
    }),
    {
      name: 'factory-planner.project',
      version: 2,
      storage: projectStorage,
      /** Version 1 had a single factory without a planet. */
      migrate: (saved) => ({ ...(saved as SavedState), otherFactories: [] }),
      /** The undo history does not survive a reload. */
      partialize: ({ projectId, version, dirty, name, description, plan, layout, otherFactories, settings }): SavedState => ({
        projectId,
        version,
        dirty,
        name,
        description,
        plan,
        layout,
        otherFactories,
        settings,
      }),
    },
  ),
);
