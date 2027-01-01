import { useMutation } from '@tanstack/react-query';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { FactoryLayout, LayoutAnalysis } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import { keepBelts } from '../../utils/belts';
import { isBus } from '../../utils/bus';
import { addGroup, PARTS_LINE, PARTS_STOCK } from '../../utils/groups';
import { keepEquipment } from '../../utils/keepEquipment';
import { EMPTY_LAYOUT, insertFragment, type SizeOf } from '../../utils/layoutEdit';
import { targetsCovering } from '../../utils/sciencePacks';
import { separateSmelting } from '../../utils/smeltingGroup';
import { equipmentOf, generate, standardFuelCycle, type Generated } from './generateFactory';
import type { SchemeChoice } from './SchemeDialog';
import { sayConflicts } from './useLayoutChanges';

/** Between factories that were added one after another. */
const FACTORY_GAP = 160;

interface GenerationInput {
  analysis?: LayoutAnalysis;
  sizeOf: SizeOf;
  /** Arranges a drawing whose elements have no places yet. */
  tidy: (drawn: FactoryLayout, plan: ProductionPlan) => FactoryLayout;
  onAdded: (nodeIds: string[]) => void;
  onReplaced: () => void;
}

/** Draws the factory that the player described, in place of the current one or below it. */
export function useGeneration({ analysis, sizeOf, tidy, onAdded, onReplaced }: GenerationInput) {
  const index = useGameIndex();
  const setLayout = useProjectStore((state) => state.setLayout);
  const takeOver = ({ plan }: SchemeChoice) => ({ ...equipmentOf(plan), targets: plan.targets, power: plan.power });
  /** Puts a drawing below another one. */
  const below = (before: FactoryLayout, fragment: FactoryLayout) => {
    const at = { x: Math.min(...before.nodes.map(({ x }) => x)), y: Math.max(...before.nodes.map((node) => node.y + sizeOf(node, before).height)) + FACTORY_GAP };
    return insertFragment(before, fragment, at, { joinBus: false, sizeOf });
  };
  const withLine = (drawn: FactoryLayout, { line }: Generated) => {
    let layout = drawn;
    const ids: string[] = [];
    for (const section of line) {
      const inserted = below(layout, tidy(section.drawn, section.plan));
      layout = inserted.layout;
      ids.push(...inserted.ids);
    }
    return ids.length === 0 ? { layout, ids } : { layout: addGroup(layout, ids, 'Linia części', PARTS_LINE).layout, ids };
  };
  /** Puts a generated factory below everything drawn so far, as a group of its own. */
  const addFactory = (generated: Generated, choice: SchemeChoice) => {
    const { layout: drawnBefore = EMPTY_LAYOUT, plan: current } = useProjectStore.getState();
    const before = keepBelts(keepEquipment(drawnBefore, analysis, current, choice.plan, index), current, choice.plan, index);
    const fragment = tidy(generated.drawn, choice.plan);
    const inserted =
      before.nodes.length === 0
        ? { layout: fragment, ids: fragment.nodes.map(({ id }) => id) }
        : below(before, fragment);
    const smelting = separateSmelting(inserted.layout);
    const grouped = addGroup(inserted.layout, inserted.ids.filter((id) => !smelting.has(id)), choice.name, choice.isPartsBlock ? PARTS_STOCK : undefined);
    const { layout: extended, ids: lineIds } = withLine(grouped.layout, generated);
    const covered = targetsCovering(current.targets, extended, choice.plan.targets);
    // Without a plant of its own the new factory is powered by the one that is already there.
    setLayout(extended, { ...equipmentOf(choice.plan), targets: targetsCovering(covered, extended, choice.line?.flatMap((section) => section.targets) ?? []), power: choice.plan.power ?? current.power });
    onAdded([...inserted.ids, ...lineIds]);
  };
  const generation = useMutation({
    mutationFn: (choice: SchemeChoice & { isAdded: boolean }) => generate(choice),
    onMutate: () => {
      const { workspace, plan, layout } = useProjectStore.getState();
      return { workspace, plan, layout };
    },
    onSuccess: (generated, { isAdded: isWanted, ...choice }, startedIn) => {
      const { drawn } = generated;
      const { arrangement } = choice;
      const { plan: current, workspace, layout } = useProjectStore.getState();
      if (!startedIn || workspace !== startedIn.workspace || current !== startedIn.plan || layout !== startedIn.layout || current.planetId !== choice.plan.planetId) {
        const what = workspace !== startedIn?.workspace ? 'otwarto inny projekt' : 'zmienił się plan lub schemat';
        useToastStore.getState().show({ tone: 'info', message: `Schemat nie został narysowany, bo w trakcie obliczeń ${what}. Narysuj go jeszcze raz.` });
        return;
      }
      const isAdded = isWanted && !choice.replacesBase;
      if (isAdded) addFactory(generated, choice);
      else {
        const tidied = tidy(drawn, choice.plan);
        const main = choice.isPartsBlock ? addGroup(tidied, tidied.nodes.map(({ id }) => id), choice.name, PARTS_STOCK).layout : tidied;
        const { layout: complete } = withLine(main, generated);
        setLayout(complete, { ...takeOver(choice), targets: choice.line
          ? targetsCovering(choice.plan.targets, complete, choice.line.flatMap((section) => section.targets))
          : choice.plan.targets });
        onReplaced();
      }
      if (arrangement === 'MAIN_BUS' && !drawn.nodes.some(isBus)) {
        const message = 'Ta fabryka jest za mała na main bus: żaden przedmiot nie ma czego zasilać po drodze. Schemat łączy etapy wprost.';
        useToastStore.getState().show({ tone: 'info', message });
      }
      sayConflicts(generated);
    },
    onError: showError,
  });

  return {
    isPending: generation.isPending,
    add: (choice: SchemeChoice) => generation.mutate({ ...standardFuelCycle(choice), isAdded: true }),
    replace: (choice: SchemeChoice) => generation.mutate({ ...standardFuelCycle(choice), isAdded: false }),
  };
}
