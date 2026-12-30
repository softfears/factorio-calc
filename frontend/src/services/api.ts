import type { BlueprintContent, ExportedBlueprint, ExportedFactory, FactoryPart, FactoryStyle, PlacedBlueprint, PoleChoice } from '../types/blueprint';
import type { CalculationResult } from '../types/calculation';
import type { DatasetSummary, GameDataset } from '../types/gameData';
import type { FactoryLayout, LayoutAnalysis, LayoutArrangement, LayoutChange } from '../types/layout';
import type { ProductionPlan } from '../types/plan';
import type { DesignedPlant, PlantChoices, PlantOrder, PowerNeed } from '../types/powerPlant';
import type { Project, ProjectContent, ProjectSummary } from '../types/project';
import type { RepairStatus } from '../types/repair';
import type { Supply, TrialStatus } from '../types/trial';
import type { BaseBlueprint, BaseSummary, Placement, PlacementRequest, PlannedWorld, WorldMap, WorldReview, WorldStatus } from '../types/world';
import { request, send } from './http';

export const datasetApi = {
  list: (signal?: AbortSignal) => request<DatasetSummary[]>('/datasets', { signal }),
  get: (id: string, signal?: AbortSignal) => request<GameDataset>(`/datasets/${encodeURIComponent(id)}`, { signal }),
  iconsUrl: (id: string) => `/api/v1/datasets/${encodeURIComponent(id)}/icons`,
};

export const calculationApi = {
  calculate: (plan: ProductionPlan, signal?: AbortSignal) =>
    request<CalculationResult>('/calculations', { method: 'POST', body: plan, signal }),
};

export const layoutApi = {
  generate: (plan: ProductionPlan, arrangement: LayoutArrangement) =>
    request<FactoryLayout>(`/factory-layouts/generate?arrangement=${arrangement}`, { method: 'POST', body: plan }),
  balance: (plan: ProductionPlan, layout: FactoryLayout) =>
    request<LayoutChange>('/factory-layouts/balance', { method: 'POST', body: { plan, layout } }),
  /** Adds machines, lines and missing ingredients until everything can work without a break. */
  optimize: (plan: ProductionPlan, layout: FactoryLayout) =>
    request<LayoutChange>('/factory-layouts/optimize', { method: 'POST', body: { plan, layout } }),
  /** Without `nodeIds` it supplies every element. */
  complete: (plan: ProductionPlan, layout: FactoryLayout, nodeIds: string[], reuse: boolean) =>
    request<LayoutChange>('/factory-layouts/complete', { method: 'POST', body: { plan, layout, nodeIds, reuse } }),
  /** Gives everything drawn one belt tier. `plan` still has the old belts. */
  changeBelts: (plan: ProductionPlan, layout: FactoryLayout, beltId: string) =>
    request<FactoryLayout>('/factory-layouts/belts', { method: 'POST', body: { plan, layout, beltId } }),
  analyze: (plan: ProductionPlan, layout: FactoryLayout, signal?: AbortSignal) =>
    request<LayoutAnalysis>('/factory-layouts/analyze', { method: 'POST', body: { plan, layout }, signal }),
};

export const blueprintApi = {
  /** Every blueprint in a text copied from the game. */
  read: (datasetId: string, text: string) =>
    request<BlueprintContent[]>('/blueprints/read', { method: 'POST', body: { datasetId, text } }),
  /** @param recipes recipes chosen for machine groups that the blueprint leaves open */
  place: (plan: ProductionPlan, text: string, index: number, recipes: Record<string, string>) =>
    request<PlacedBlueprint>('/blueprints/place', { method: 'POST', body: { plan, text, index, recipes } }),
  /** Lays the drawn factory out on the grid of the game. */
  export: (
    plan: ProductionPlan,
    layout: FactoryLayout,
    name: string,
    choices: { poles: PoleChoice; part: FactoryPart; style: FactoryStyle },
    signal?: AbortSignal,
  ) => request<ExportedBlueprint>('/blueprints/export', { method: 'POST', body: { plan, layout, name, ...choices }, signal }),
};

export const trialApi = {
  /** Builds a blueprint in the real game and plays it in the background. */
  start: (plan: ProductionPlan, { text, ports, stocks, copies, laboratories }: ExportedBlueprint, supply: Supply) =>
    request<TrialStatus>('/trials', { method: 'POST', body: { plan, text, ports, stocks, copies, hasLaboratories: laboratories !== undefined, supply } }),
  get: (id: string, signal?: AbortSignal) => request<TrialStatus>(`/trials/${id}`, { signal }),
  stop: async (id: string) => {
    await send(`/trials/${id}`, { method: 'DELETE' });
  },
};

export const repairApi = {
  /**
   * Builds the factory with more of what ran short and plays it, again and again, in the background.
   *
   * @param trialId the trial that showed what is wrong; the repair ends it
   */
  start: (factory: ExportedFactory, supply: Supply, trialId?: string) =>
    request<RepairStatus>('/repairs', { method: 'POST', body: { factory, supply, trialId } }),
  get: (id: string, signal?: AbortSignal) => request<RepairStatus>(`/repairs/${id}`, { signal }),
  blueprint: (id: string) => request<ExportedBlueprint>(`/repairs/${id}/blueprint`),
  stop: async (id: string) => {
    await send(`/repairs/${id}`, { method: 'DELETE' });
  },
};

export const projectApi = {
  list: (signal?: AbortSignal) => request<ProjectSummary[]>('/projects', { signal }),
  get: (id: string) => request<Project>(`/projects/${id}`),
  create: (content: ProjectContent) => request<Project>('/projects', { method: 'POST', body: content }),
  update: (id: string, version: number, content: ProjectContent) =>
    request<Project>(`/projects/${id}`, { method: 'PUT', body: { ...content, version } }),
  duplicate: (id: string) => request<Project>(`/projects/${id}/duplicate`, { method: 'POST' }),
  remove: async (id: string) => {
    await send(`/projects/${id}`, { method: 'DELETE' });
  },
  exportFile: async (id: string) => (await send(`/projects/${id}/export`)).blob(),
  importFile: (content: unknown) => request<Project>('/projects/import', { method: 'POST', body: content }),
};

export const worldApi = {
  list: (signal?: AbortSignal) => request<WorldStatus[]>('/worlds', { signal }),
  /** Takes a save, or the file written by the export mod. The world is then read in the background. */
  add: (file: File) => {
    const body = new FormData();
    body.append('file', file);
    return request<WorldStatus>('/worlds', { method: 'POST', body });
  },
  review: (id: string, signal?: AbortSignal) => request<WorldReview>(`/worlds/${id}/review`, { signal }),
  map: (id: string, signal?: AbortSignal) => request<WorldMap>(`/worlds/${id}/map`, { signal }),
  power: (id: string, signal?: AbortSignal) => request<PowerNeed>(`/worlds/${id}/power`, { signal }),
  /** @param withLayout `false` gives only the settings: research, belts and the planet */
  plan: (id: string, surface: number, withLayout: boolean) =>
    request<PlannedWorld>(`/worlds/${id}/plan?surface=${surface}&layout=${withLayout}`),
  base: (id: string, surface: number, signal?: AbortSignal) => request<BaseSummary>(`/worlds/${id}/base?surface=${surface}`, { signal }),
  blueprint: (id: string, surface: number, flooringId?: string) =>
    request<BaseBlueprint>(`/worlds/${id}/blueprint?surface=${surface}${flooringId === undefined ? '' : `&flooring=${encodeURIComponent(flooringId)}`}`),
  place: (id: string, body: PlacementRequest, signal?: AbortSignal) => request<Placement>(`/worlds/${id}/placement`, { method: 'POST', body, signal }),
  remove: async (id: string) => {
    await send(`/worlds/${id}`, { method: 'DELETE' });
  },
  exportModUrl: (series: string) => `/api/v1/worlds/export-mod?series=${series}`,
};

export const powerPlantApi = {
  choices: (datasetId: string, signal?: AbortSignal) =>
    request<PlantChoices[]>(`/power-plants/choices?datasetId=${encodeURIComponent(datasetId)}`, { signal }),
  design: (order: PlantOrder, signal?: AbortSignal) => request<DesignedPlant>('/power-plants', { method: 'POST', body: order, signal }),
};
