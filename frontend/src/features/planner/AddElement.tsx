import { ArrowDownToLine, Rows3, Truck, type LucideIcon } from 'lucide-react';
import { RecipePicker } from '../recipes/RecipePicker';
import recipeStyles from '../recipes/recipes.module.css';
import { useGameIndex } from '../../hooks/useGameData';
import type { FactoryLayout, LayoutNode } from '../../types/layout';
import { addNode, connect, laneOf } from '../../utils/layoutEdit';

/** A connector dragged onto the empty canvas. */
export interface AddRequest {
  x: number;
  y: number;
  link: { nodeId: string; itemId: string; from: 'source' | 'target' };
}

interface AddElementProps {
  request: AddRequest;
  layout: FactoryLayout;
  onAdded: (layout: FactoryLayout, nodeId: string) => void;
  onClose: () => void;
}

/** Asks what to join with a dragged connector and puts it on the canvas. */
export function AddElement({ request, layout, onAdded, onClose }: AddElementProps) {
  const index = useGameIndex();
  const { link } = request;

  const add = (node: Pick<LayoutNode, 'type' | 'recipeId' | 'itemId' | 'machineCount'>) => {
    const { layout: extended, id } = addNode(layout, { ...node, x: request.x, y: request.y });
    const [source, target] = link.from === 'source' ? [link.nodeId, id] : [id, link.nodeId];
    onAdded(connect(extended, source, target, link.itemId), id);
  };
  const addMachines = (recipeId: string) => {
    const hasMachine = !index.recipes.get(recipeId)?.machineless;
    add({ type: 'MACHINES', recipeId, machineCount: hasMachine ? 1 : undefined });
  };

  const name = index.itemName(link.itemId);
  const isOutput = link.from === 'source';
  const lane = laneOf(layout, link.itemId);
  const joinBus = () => {
    if (!lane) return add({ type: 'BUS', itemId: link.itemId });
    const [source, target] = isOutput ? [link.nodeId, lane.id] : [lane.id, link.nodeId];
    onAdded(connect(layout, source, target, link.itemId), link.nodeId);
  };
  const choices: { icon: LucideIcon; label: string; run: () => void }[] = [
    { icon: Rows3, label: lane ? 'Istniejąca linia magistrali' : 'Nowa linia magistrali', run: joinBus },
    {
      icon: isOutput ? ArrowDownToLine : Truck,
      label: isOutput ? 'Odbiór z fabryki' : 'Dostawa z zewnątrz',
      run: () => add({ type: isOutput ? 'SINK' : 'SOURCE', itemId: link.itemId }),
    },
  ];
  return (
    <RecipePicker
      title={isOutput ? `Dokąd przekazać: ${name}` : `Skąd wziąć: ${name}`}
      recipes={isOutput ? index.recipesConsuming(link.itemId) : index.recipesProducing(link.itemId)}
      onPick={addMachines}
      onClose={onClose}
      extra={choices.map(({ icon: Icon, label, run }) => (
        <button
          key={label}
          type="button"
          className={recipeStyles.option}
          onClick={() => {
            run();
            onClose();
          }}
        >
          <span className={recipeStyles.optionHead}>
            <Icon size={24} aria-hidden />
            <span className={recipeStyles.optionName}>{label}</span>
          </span>
        </button>
      ))}
    />
  );
}
