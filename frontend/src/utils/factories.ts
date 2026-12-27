import type { FactoryLayout } from '../types/layout';

/** Elements that came together keep a common prefix; those added one by one stand alone until they are connected. */
function origin(id: string): string {
  if (id.startsWith('node/')) return id;
  return /^(part|chain)-\d+(?=\/)/.exec(id)?.[0] ?? '';
}

/** Tells factories that stand beside each other in one drawing apart: the factory of every element, by element id. */
export function factoriesOf(layout: FactoryLayout): Map<string, string> {
  const parent = new Map<string, string>();
  const root = (key: string): string => {
    let top = key;
    for (let up = parent.get(top); up !== undefined; up = parent.get(top)) top = up;
    return top;
  };
  for (const { source, target } of layout.edges) {
    const [a, b] = [root(origin(source)), root(origin(target))];
    if (a !== b) parent.set(a, b);
  }
  return new Map(layout.nodes.map(({ id }) => [id, root(origin(id))]));
}
