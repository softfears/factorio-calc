import type { FactoryLayout, LayoutNode, NodeState } from '../types/layout';

/** Edits of single values on the canvas. A value typed by hand is locked, so balancing works around it. */

export const countEdit = (machineCount: number): Partial<LayoutNode> => ({ machineCount, lock: {} });

/** Keeps the exact stream and places as many machines as it takes. */
export function streamEdit(node: LayoutNode, state: NodeState | undefined, itemId: string, ratePerSecond: number): Partial<LayoutNode> {
  if (node.type !== 'MACHINES') return { ratePerSecond };
  const full = [...(state?.fullInputs ?? []), ...(state?.fullOutputs ?? [])].find((amount) => amount.itemId === itemId);
  const perMachine = full && node.machineCount ? full.perSecond / node.machineCount : 0;
  const machineCount = perMachine > 0 ? Math.max(1, Math.ceil(ratePerSecond / perMachine - 1e-6)) : node.machineCount;
  return { machineCount, lock: { itemId, ratePerSecond } };
}

/** Machines and limited deliveries have a value to keep; a demand is always kept. */
export const isLockable = (node: LayoutNode): boolean =>
  (node.type === 'MACHINES' && node.machineCount !== undefined) || (node.type === 'SOURCE' && node.ratePerSecond !== undefined);

export const isBuilt = (node: LayoutNode): boolean =>
  node.machineCount !== undefined && node.machineCount > 0 && (node.builtCount ?? 0) >= node.machineCount;

function editEach(layout: FactoryLayout, ids: ReadonlySet<string>, edit: (node: LayoutNode) => LayoutNode): FactoryLayout {
  return { ...layout, nodes: layout.nodes.map((node) => (ids.has(node.id) ? edit(node) : node)) };
}

export function setLocked(layout: FactoryLayout, ids: ReadonlySet<string>, locked: boolean): FactoryLayout {
  return editEach(layout, ids, (node) =>
    isLockable(node) ? { ...node, lock: locked ? (node.lock ?? {}) : undefined } : node,
  );
}

export function setBuilt(layout: FactoryLayout, ids: ReadonlySet<string>, built: boolean): FactoryLayout {
  return editEach(layout, ids, (node) =>
    node.machineCount === undefined ? node : { ...node, builtCount: built ? node.machineCount : undefined },
  );
}
