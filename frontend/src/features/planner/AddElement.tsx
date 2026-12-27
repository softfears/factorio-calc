import { ArrowDownToLine, Rows3, Truck, type LucideIcon } from 'lucide-react';
import { RecipePicker } from '../recipes/RecipePicker';
import recipeStyles from '../recipes/recipes.module.css';
import { ItemPicker } from '../items/ItemPicker';
import { useGameIndex } from '../../hooks/useGameData';
import type { FactoryLayout, LayoutNode } from '../../types/layout';
import { addNode, connect, laneOf } from '../../utils/layoutEdit';

export interface AddRequest {
  /** Any kind, when the element is to be joined with a connector dragged onto the empty canvas. */
  kind: 'MACHINES' | 'SOURCE' | 'SINK' | 'BUS' | 'LINKED';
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

const PICKER_TITLES = {
  SOURCE: 'Co przyjeżdża do fabryki?',
  SINK: 'Co opuszcza fabrykę?',
  BUS: 'Co ma płynąć magistralą?',
};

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
  if (request.kind === 'MACHINES') {
    return (
      <RecipePicker title="Dodaj maszyny" recipes={index.dataset.recipes} onPick={addMachines} onClose={onClose} />
    );
  }
  const type = request.kind === 'LINKED' ? 'SOURCE' : request.kind;
  return (
    <ItemPicker
      title={PICKER_TITLES[type]}
      onPick={(itemId) => add({ type, itemId })}
      onClose={onClose}
    />
  );
}
