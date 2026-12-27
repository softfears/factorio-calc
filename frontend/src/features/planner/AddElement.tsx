import { ArrowDownToLine, Truck } from 'lucide-react';
import { RecipePicker } from '../recipes/RecipePicker';
import recipeStyles from '../recipes/recipes.module.css';
import { ItemPicker } from '../items/ItemPicker';
import { useGameIndex } from '../../hooks/useGameData';
import type { FactoryLayout, LayoutNode } from '../../types/layout';
import { addNode, connect } from '../../utils/layoutEdit';

export interface AddRequest {
  /** Any kind, when the element is to be joined with a connector dragged onto the empty canvas. */
  kind: 'MACHINES' | 'SOURCE' | 'SINK' | 'LINKED';
  x: number;
  y: number;
  link?: { nodeId: string; itemId: string; from: 'source' | 'target' };
}

interface AddElementProps {
  request: AddRequest;
  layout: FactoryLayout;
  onAdded: (layout: FactoryLayout, nodeId: string) => void;
  onClose: () => void;
}

/** Asks what to add and puts it on the canvas, connected when the request came from a connector. */
export function AddElement({ request, layout, onAdded, onClose }: AddElementProps) {
  const index = useGameIndex();
  const { link } = request;

  const add = (node: Pick<LayoutNode, 'type' | 'recipeId' | 'itemId' | 'machineCount'>) => {
    const { layout: extended, id } = addNode(layout, { ...node, x: request.x, y: request.y });
    if (!link) return onAdded(extended, id);
    const [source, target] = link.from === 'source' ? [link.nodeId, id] : [id, link.nodeId];
    onAdded(connect(extended, source, target, link.itemId), id);
  };
  const addMachines = (recipeId: string) => {
    const hasMachine = !index.recipes.get(recipeId)?.machineless;
    add({ type: 'MACHINES', recipeId, machineCount: hasMachine ? 1 : undefined });
  };

  if (link) {
    const name = index.itemName(link.itemId);
    const isOutput = link.from === 'source';
    const EndIcon = isOutput ? ArrowDownToLine : Truck;
    return (
      <RecipePicker
        title={isOutput ? `Dokąd przekazać: ${name}` : `Skąd wziąć: ${name}`}
        recipes={isOutput ? index.recipesConsuming(link.itemId) : index.recipesProducing(link.itemId)}
        onPick={addMachines}
        onClose={onClose}
        extra={
          <button
            type="button"
            className={recipeStyles.option}
            onClick={() => {
              add({ type: isOutput ? 'SINK' : 'SOURCE', itemId: link.itemId });
              onClose();
            }}
          >
            <span className={recipeStyles.optionHead}>
              <EndIcon size={24} aria-hidden />
              <span className={recipeStyles.optionName}>{isOutput ? 'Odbiór z fabryki' : 'Dostawa z zewnątrz'}</span>
            </span>
          </button>
        }
      />
    );
  }
  if (request.kind === 'MACHINES') {
    return (
      <RecipePicker title="Dodaj maszyny" recipes={index.dataset.recipes} onPick={addMachines} onClose={onClose} />
    );
  }
  const type = request.kind === 'SOURCE' ? 'SOURCE' : 'SINK';
  return (
    <ItemPicker
      title={type === 'SOURCE' ? 'Co przyjeżdża do fabryki?' : 'Co opuszcza fabrykę?'}
      onPick={(itemId) => add({ type, itemId })}
      onClose={onClose}
    />
  );
}
