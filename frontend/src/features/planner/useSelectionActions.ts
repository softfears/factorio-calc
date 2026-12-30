import { Copy, CopyPlus, Group, Lock, LockOpen, PackageCheck, Scissors, Trash2, Ungroup, WandSparkles, Wrench } from 'lucide-react';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { showError } from '../../stores/toastStore';
import type { FactoryLayout } from '../../types/layout';
import { fragmentOf, fragmentToText } from '../../utils/fragment';
import { addGroup } from '../../utils/groups';
import { insertFragment, removeElements, type SizeOf } from '../../utils/layoutEdit';
import { isLockable, setBuilt, setLocked } from '../../utils/nodeEdits';
import { removeShown } from '../../utils/smeltingGroup';
import type { MenuAction } from './ContextMenu';
import type { useFlowView } from './useFlowView';

interface SelectionInput {
  layout: FactoryLayout;
  view: ReturnType<typeof useFlowView>;
  sizeOf: SizeOf;
  /** Supplies the chosen elements, from what is already made if `reuse` is set. */
  complete: (reuse: boolean) => void;
}

/** What can be done with the chosen elements of the drawing. */
export function useSelectionActions({ layout, view, sizeOf, complete }: SelectionInput) {
  const index = useGameIndex();
  const datasetId = useProjectStore((state) => state.plan.datasetId);
  const setLayout = useProjectStore((state) => state.setLayout);
  const { selectedIds, selectedGroup } = view;

  const insertCopy = (fragment: FactoryLayout, at: { x: number; y: number }) => {
    const inserted = insertFragment(layout, fragment, at, { joinBus: false, sizeOf });
    setLayout(inserted.layout);
    view.select(...inserted.ids);
  };
  const selectionText = () => (selectedIds.size > 0 ? fragmentToText(fragmentOf(layout, selectedIds), datasetId) : undefined);
  const removeChosen = () => setLayout(removeShown(layout, [...selectedIds], []));
  const duplicate = () => {
    const chosen = layout.nodes.filter(({ id }) => selectedIds.has(id));
    const at = { x: Math.min(...chosen.map(({ x }) => x)), y: Math.max(...chosen.map((node) => node.y + sizeOf(node, layout).height)) + 40 };
    insertCopy(fragmentOf(layout, selectedIds), at);
  };
  const copySelected = (cut: boolean) => {
    const text = selectionText();
    if (text === undefined) return;
    navigator.clipboard.writeText(text).then(() => cut && removeChosen()).catch(showError);
  };
  const groupSelected = () => {
    const main = layout.nodes.find(({ id, recipeId }) => recipeId && selectedIds.has(id) && !layout.edges.some((edge) => edge.source === id && selectedIds.has(edge.target)));
    const grouped = addGroup(layout, [...selectedIds], main?.recipeId ? index.recipeName(main.recipeId) : 'Nowa grupa');
    setLayout(grouped.layout);
    view.select(grouped.id);
  };
  const ungroup = () => {
    if (!selectedGroup) return;
    setLayout(removeElements(layout, [selectedGroup.id], []));
    view.select(...selectedGroup.nodeIds);
  };
  const markBuilt = (built: boolean) => setLayout(setBuilt(layout, selectedIds, built));

  /** For the menu of the right mouse button. */
  const menuActions = (): MenuAction[] => {
    const chosen = layout.nodes.filter(({ id }) => selectedIds.has(id));
    const lockable = chosen.filter(isLockable);
    const isLocked = lockable.length > 0 && lockable.every(({ lock }) => lock);
    const hasMachines = chosen.some(({ machineCount }) => machineCount !== undefined);
    return [
      { icon: Wrench, label: 'Uzupełnij składniki', shortcut: 'A', run: () => complete(true) },
      { icon: WandSparkles, label: 'Uzupełnij osobnym łańcuchem', run: () => complete(false) },
      ...(lockable.length > 0
        ? [{ icon: isLocked ? LockOpen : Lock, label: isLocked ? 'Odblokuj wartość' : 'Zablokuj wartość', run: () => setLayout(setLocked(layout, selectedIds, !isLocked)) }]
        : []),
      ...(hasMachines ? [{ icon: PackageCheck, label: 'Oznacz jako zbudowane', run: () => markBuilt(true) }] : []),
      selectedGroup
        ? { icon: Ungroup, label: 'Rozwiąż grupę', run: ungroup }
        : { icon: Group, label: 'Zgrupuj', run: groupSelected },
      { icon: Copy, label: 'Kopiuj', shortcut: 'Ctrl+C', run: () => copySelected(false) },
      { icon: Scissors, label: 'Wytnij', shortcut: 'Ctrl+X', run: () => copySelected(true) },
      { icon: CopyPlus, label: 'Duplikuj', run: duplicate },
      { icon: Trash2, label: 'Usuń', shortcut: 'Del', danger: true, run: removeChosen },
    ];
  };

  return { insertCopy, selectionText, removeChosen, groupSelected, ungroup, markBuilt, menuActions };
}
