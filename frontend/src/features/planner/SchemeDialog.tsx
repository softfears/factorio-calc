import { useMemo, useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { LayoutArrangement } from '../../types/layout';
import type { PowerSettings, ProductionPlan } from '../../types/plan';
import { planBeltId } from '../../utils/belts';
import { hasGoals } from '../../utils/plan';
import { technologiesFor, withResearch } from '../../utils/research';
import { sciencePacksFor, usualPacks } from '../../utils/sciencePacks';
import { BeltPicker } from '../logistics/BeltPicker';
import { PowerEditor } from '../power/PowerEditor';
import { LabPicker } from '../research/LabPicker';
import { SmeltingEquipment } from '../smelting/SmeltingEquipment';
import { PackPicker } from './PackPicker';
import { SmeltingPicker } from './SmeltingPicker';
import styles from './planner.module.css';
import { DEFAULT_PACKS_PER_MINUTE, starterGoals, toTargets } from './starterGoals';
import { StylePicker } from './StylePicker';

/** Goals that are not a list of typical products. */
const PACKS = 'packs';
const CALCULATOR = 'calculator';
const ONLY_POWER = 'power';
const DEFAULT_MEGAWATTS = 40;

export interface SchemeChoice {
  /** Settings of the project with the goals of this factory. */
  plan: ProductionPlan;
  arrangement: LayoutArrangement;
  name: string;
}

interface SchemeDialogProps {
  /** `add` puts the factory next to what is drawn, `replace` draws everything anew. */
  mode: 'add' | 'replace';
  isEmpty: boolean;
  tabs?: ReactNode;
  onChoose: (choice: SchemeChoice) => void;
  onClose: () => void;
}

/** Chooses what a factory makes and how to draw it. */
export function SchemeDialog({ mode, isEmpty, tabs, onChoose, onClose }: SchemeDialogProps) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  /** Settings changed here reach the project only with the factory. */
  const [draft, setDraft] = useState(plan);
  const [arrangement, setArrangement] = useState<LayoutArrangement>('MAIN_BUS');
  const packs = sciencePacksFor(plan, index);
  const goals = starterGoals(plan.planetId).filter(({ items }) => items.every((id) => index.items.has(id)));
  const [chosenPacks, setChosenPacks] = useState<ReadonlySet<string>>(() => new Set(usualPacks(packs)));
  const { power } = draft;
  const setPower = (next: PowerSettings | undefined) => setDraft((current) => ({ ...current, power: next }));
  const hasTargets = plan.targets.length > 0;
  const [goalId, setGoalId] = useState(mode === 'replace' && hasTargets ? CALCULATOR : PACKS);
  const [perMinute, setPerMinute] = useState(DEFAULT_PACKS_PER_MINUTE);
  const [hasLabs, setHasLabs] = useState(false);
  /** Another than the suggested one. It counts only as long as the chosen packs are enough for it. */
  const [technologyId, setTechnologyId] = useState<string>();

  const options = [
    { value: PACKS, label: 'Pakiety nauki' },
    ...goals.map(({ id, name }) => ({ value: id, label: name })),
    ...(hasTargets ? [{ value: CALCULATOR, label: 'Cele z kalkulatora' }] : []),
    ...(power ? [{ value: ONLY_POWER, label: 'Sama elektrownia' }] : []),
  ];
  const goal = goals.find(({ id }) => id === goalId);
  const wanted = packs.filter(({ itemId }) => chosenPacks.has(itemId));
  const items = goalId === PACKS ? wanted.map(({ itemId }) => itemId) : (goal?.items ?? []);
  const technologies = useMemo(() => technologiesFor(index, chosenPacks), [index, chosenPacks]);
  const technology = technologies.find(({ id }) => id === technologyId) ?? technologies[0];
  const research = goalId === PACKS && hasLabs ? technology : undefined;
  const targets = goalId === CALCULATOR ? plan.targets : withResearch(toTargets(items, perMinute), research, perMinute);
  const packNames = `Pakiety: ${wanted.map((pack) => pack.name.toLowerCase()).join(', ')}${research ? ' + laboratoria' : ''}`;
  const name = goalId === PACKS ? packNames : options.find(({ value }) => value === goalId)?.label;
  const chosen: ProductionPlan = { ...draft, targets };
  const isReady = goalId === ONLY_POWER ? hasGoals(chosen) : targets.length > 0;
  const replacesTargets = mode === 'replace' && hasTargets && goalId !== CALCULATOR;

  const chooseGoal = (id: string) => {
    setGoalId(id);
    setPerMinute(goals.find((candidate) => candidate.id === id)?.perMinute ?? DEFAULT_PACKS_PER_MINUTE);
    if (id === ONLY_POWER && power?.extraMegawatts === 0) setPower({ ...power, extraMegawatts: DEFAULT_MEGAWATTS });
  };
  const choosePower = (next: PowerSettings | undefined) => {
    setPower(next);
    if (!next && goalId === ONLY_POWER) chooseGoal(PACKS);
  };
  const draw = () => {
    onChoose({ plan: chosen, arrangement, name: name ?? '' });
    onClose();
  };

  return (
    <Dialog
      title={mode === 'add' ? 'Co dodać do fabryki?' : 'Schemat fabryki'}
      onClose={onClose}
      width={760}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Anuluj
          </Button>
          <Button variant="primary" disabled={!isReady} onClick={draw}>
            {mode === 'add' ? 'Dodaj fabrykę' : 'Narysuj'}
          </Button>
        </>
      }
    >
      {tabs}
      <div className={styles.goal}>
        <Field label="Co ma powstawać">
          <Select label="Co ma powstawać" value={goalId} options={options} onChange={chooseGoal} />
        </Field>
        {(goalId === PACKS || goal) && (
          <Field label="Ile każdego produktu na minutę">
            <NumberField label="Ile każdego produktu na minutę" value={perMinute} min={1} max={100_000} onChange={setPerMinute} />
          </Field>
        )}
        {goalId === PACKS ? (
          <PackPicker packs={packs} chosen={chosenPacks} onChange={setChosenPacks} />
        ) : (
          <div className={styles.goalItems}>
            {targets.map(({ itemId }) => (
              <ItemIcon key={itemId} id={itemId} size={28} />
            ))}
          </div>
        )}
      </div>
      <h3 className={styles.dialogPart}>Jak ułożyć</h3>
      <StylePicker
        style={arrangement === 'MAIN_BUS' ? 'MAIN_BUS' : 'COMPACT'}
        onChange={(style) => setArrangement(style === 'MAIN_BUS' ? 'MAIN_BUS' : 'CHAIN')}
      />
      {goalId === PACKS && wanted.length > 0 && (
        <>
          <h3 className={styles.dialogPart}>Laboratoria i badania</h3>
          <LabPicker
            isOn={hasLabs}
            onToggle={setHasLabs}
            technologies={technologies}
            technology={technology}
            onChoose={setTechnologyId}
            plan={chosen}
            onChange={setDraft}
            perMinute={perMinute}
          />
        </>
      )}
      <h3 className={styles.dialogPart}>Jakie taśmy</h3>
      <BeltPicker
        beltId={planBeltId(draft, index)}
        onChange={(beltId) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, beltId } }))}
      />
      {goalId !== ONLY_POWER && (
        <>
          <h3 className={styles.dialogPart}>Przepalanie rudy</h3>
          <SmeltingPicker smelting={draft.smelting} onChange={(smelting) => setDraft((current) => ({ ...current, smelting }))} />
          <SmeltingEquipment plan={chosen} onChange={setDraft} />
        </>
      )}
      <h3 className={styles.dialogPart}>Skąd prąd</h3>
      <PowerEditor plan={plan} power={power} onChange={choosePower} />
      {mode === 'add' && !isEmpty && <p className={styles.note}>Nowa fabryka stanie pod obecną, jako osobna grupa. To, co już narysowane, zostaje bez zmian.</p>}
      {mode === 'replace' && !isEmpty && (
        <p className={styles.note}>
          Nowy schemat zastąpi cały obecny rysunek. Poprzedni przywrócisz przyciskiem Cofnij. Aby postawić kolejną fabrykę obok, użyj przycisku Dodaj.
        </p>
      )}
      {replacesTargets && <p className={styles.note}>Wybrane produkty zastąpią też cele w kalkulatorze.</p>}
    </Dialog>
  );
}
