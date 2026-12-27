import { ReactFlowProvider } from '@xyflow/react';
import { FactoryPlanner } from '../features/planner/FactoryPlanner';
import { PlanetTabs } from '../features/planets/PlanetTabs';
import { useProjectStore } from '../stores/projectStore';
import page from './page.module.css';

/** A planner for every planet; each starts with its own view and selection. */
export function PlannerPage() {
  const planetId = useProjectStore((state) => state.plan.planetId);
  return (
    <div className={page.planets}>
      <PlanetTabs />
      <ReactFlowProvider key={planetId ?? ''}>
        <FactoryPlanner />
      </ReactFlowProvider>
    </div>
  );
}
