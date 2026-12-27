import { ReactFlowProvider } from '@xyflow/react';
import { FactoryPlanner } from '../features/planner/FactoryPlanner';

export function PlannerPage() {
  return (
    <ReactFlowProvider>
      <FactoryPlanner />
    </ReactFlowProvider>
  );
}
