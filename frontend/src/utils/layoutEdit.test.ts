import { describe, expect, it } from 'vitest';
import { autoLayout } from './autoLayout';
import { addNode, changeNode, connect, EMPTY_LAYOUT, moveNodes, removeElements } from './layoutEdit';

function sample() {
  const ore = addNode(EMPTY_LAYOUT, { type: 'SOURCE', itemId: 'iron-ore', x: 3, y: 12 });
  const plate = addNode(ore.layout, { type: 'MACHINES', recipeId: 'iron-plate', machineCount: 1, x: 300, y: 0 });
  return { layout: connect(plate.layout, ore.id, plate.id, 'iron-ore'), ore: ore.id, plate: plate.id };
}

describe('layout edits', () => {
  it('snaps new elements to the grid and never repeats an id', () => {
    const { layout, ore } = sample();
    expect(layout.nodes[0]).toMatchObject({ x: 0, y: 20 });
    const again = addNode(removeElements(layout, [ore], []), { type: 'SOURCE', itemId: 'coal', x: 0, y: 0 });
    expect(new Set(again.layout.nodes.map(({ id }) => id)).size).toBe(2);
  });

  it('does not repeat a connection', () => {
    const { layout, ore, plate } = sample();
    expect(connect(layout, ore, plate, 'iron-ore')).toBe(layout);
  });

  it('removes connections together with their element', () => {
    const { layout, ore } = sample();
    expect(removeElements(layout, [ore], [])).toMatchObject({ nodes: [{ recipeId: 'iron-plate' }], edges: [] });
  });

  it('changes one element and leaves the original untouched', () => {
    const { layout, plate } = sample();
    expect(changeNode(layout, plate, { machineCount: 5 }).nodes[1]?.machineCount).toBe(5);
    expect(layout.nodes[1]?.machineCount).toBe(1);
  });

  it('reports a move only when a position differs', () => {
    const { layout, plate } = sample();
    expect(moveNodes(layout, new Map([[plate, { x: 300, y: 0 }]]))).toBeUndefined();
    expect(moveNodes(layout, new Map([[plate, { x: 340, y: 0 }]]))?.nodes[1]?.x).toBe(340);
  });
});

describe('autoLayout', () => {
  it('puts suppliers to the left of consumers without overlap', () => {
    const { layout } = sample();
    const [ore, plate] = autoLayout(layout, () => ({ width: 250, height: 100 })).nodes;
    expect((ore?.x ?? 0) + 250).toBeLessThan(plate?.x ?? 0);
  });
});
