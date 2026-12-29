import type { FactoryLayout } from './layout';
import type { ProductionPlan, ProductionTarget, RateUnit } from './plan';

/** Factory of an uploaded world. The world may be deleted in the meantime. */
export interface BaseReference {
  worldId: string;
  surface: number;
}

export interface ProjectSettings {
  rateUnit: RateUnit;
  /** What the project extends. */
  base?: BaseReference;
}

/** A factory of the project on another planet than the open one. The planet is in the plan. */
export interface PlanetFactory {
  plan: ProductionPlan;
  layout?: FactoryLayout;
}

export interface ProjectContent {
  name: string;
  description?: string;
  plan: ProductionPlan;
  layout?: FactoryLayout;
  otherFactories: PlanetFactory[];
  settings: ProjectSettings;
}

export interface Project extends ProjectContent {
  id: string;
  version: number;
  createdAt: string;
  updatedAt: string;
}

export interface ProjectSummary {
  id: string;
  name: string;
  description?: string;
  datasetId: string;
  targets: ProductionTarget[];
  updatedAt: string;
}
