import type { FactoryLayout } from '../types/layout';

/** Copying parts of a drawing, also as text that can be sent to somebody. */

const FORMAT = 'factory-planner/fragment-1';

/** The chosen elements with the connections and whole groups between them, under short ids of their own. */
export function fragmentOf(layout: FactoryLayout, nodeIds: ReadonlySet<string>): FactoryLayout {
  const nodes = layout.nodes.filter(({ id }) => nodeIds.has(id));
  const ids = new Map(nodes.map(({ id }, position) => [id, `n${position + 1}`]));
  const idOf = (id: string) => ids.get(id) ?? id;
  return {
    nodes: nodes.map((node) => ({ ...node, id: idOf(node.id), builtCount: undefined })),
    edges: layout.edges
      .filter(({ source, target }) => ids.has(source) && ids.has(target))
      .map((edge, position) => ({ ...edge, id: `e${position + 1}`, source: idOf(edge.source), target: idOf(edge.target) })),
    groups: layout.groups
      ?.filter((group) => group.nodeIds.every((id) => ids.has(id)))
      .map((group, position) => ({ ...group, id: `g${position + 1}`, nodeIds: group.nodeIds.map(idOf) })),
  };
}

export const fragmentToText = (fragment: FactoryLayout, datasetId: string): string =>
  JSON.stringify({ format: FORMAT, datasetId, ...fragment });

interface CopiedFragment {
  datasetId: string;
  fragment: FactoryLayout;
}

const isRecord = (value: unknown): value is Record<string, unknown> => typeof value === 'object' && value !== null;

/** `undefined` when the text is something else. The backend checks the content like any other drawing. */
export function fragmentFromText(text: string): CopiedFragment | undefined {
  if (!text.trimStart().startsWith(`{"format":"${FORMAT}"`)) return undefined;
  let content: unknown;
  try {
    content = JSON.parse(text);
  } catch {
    return undefined;
  }
  if (!isRecord(content) || !Array.isArray(content.nodes) || !Array.isArray(content.edges)) return undefined;
  const ids = new Set(content.nodes.map((node: unknown) => (isRecord(node) ? node.id : undefined)));
  const complete =
    content.nodes.length > 0 &&
    content.nodes.every((node: unknown) => isRecord(node) && typeof node.id === 'string' && typeof node.x === 'number' && typeof node.y === 'number') &&
    content.edges.every((edge: unknown) => isRecord(edge) && ids.has(edge.source) && ids.has(edge.target));
  if (!complete) return undefined;
  const { nodes, edges, groups } = content as unknown as FactoryLayout;
  return { datasetId: String(content.datasetId), fragment: { nodes, edges, groups: Array.isArray(groups) ? groups : undefined } };
}
