import type { FactoryLayout } from './layout';
import type { ProductionPlan, ProductionTarget, RateUnit } from './plan';

export interface ProjectSettings {
  rateUnit: RateUnit;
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
