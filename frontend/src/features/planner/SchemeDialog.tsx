import { useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { LayoutArrangement } from '../../types/layout';
import type { PowerSettings, ProductionPlan } from '../../types/plan';
import { planBeltId } from '../../utils/belts';
import { flooringsFor } from '../../utils/floorings';
import { hasGoals } from '../../utils/plan';
import { sciencePacksFor } from '../../utils/sciencePacks';
import { FlooringPicker } from '../flooring/FlooringPicker';
import { BeltPicker } from '../logistics/BeltPicker';
import { PowerEditor } from '../power/PowerEditor';
import { SmeltingEquipment } from '../smelting/SmeltingEquipment';
import { BusSidePicker } from './BusSidePicker';
import { PackPicker } from './PackPicker';
import { SmeltingPicker } from './SmeltingPicker';
import styles from './planner.module.css';
import { starterGoals, toTargets } from './starterGoals';
import { StylePicker } from './StylePicker';

/** Goals that are not a list of typical products. */
const PACKS = 'packs';
const CALCULATOR = 'calculator';
const ONLY_POWER = 'power';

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
  const [chosenPacks, setChosenPacks] = useState<ReadonlySet<string>>(new Set());
  const { power } = draft;
  const setPower = (next: PowerSettings | undefined) => setDraft((current) => ({ ...current, power: next }));
  const hasTargets = plan.targets.length > 0;
  const [goalId, setGoalId] = useState(mode === 'replace' && hasTargets ? CALCULATOR : PACKS);
  const [perMinute, setPerMinute] = useState<number>();

  const options = [
    { value: PACKS, label: 'Pakiety nauki' },
    ...goals.map(({ id, name }) => ({ value: id, label: name })),
    ...(hasTargets ? [{ value: CALCULATOR, label: 'Cele z kalkulatora' }] : []),
    ...(power ? [{ value: ONLY_POWER, label: 'Sama elektrownia' }] : []),
  ];
  const goal = goals.find(({ id }) => id === goalId);
  const wanted = packs.filter(({ itemId }) => chosenPacks.has(itemId));
  const items = goalId === PACKS ? wanted.map(({ itemId }) => itemId) : (goal?.items ?? []);
  const targets = goalId === CALCULATOR ? plan.targets : perMinute === undefined ? [] : toTargets(items, perMinute);
  const name = goalId === PACKS ? `Pakiety: ${wanted.map((pack) => pack.name.toLowerCase()).join(', ')}` : options.find(({ value }) => value === goalId)?.label;
  const chosen: ProductionPlan = { ...draft, targets };
  const isReady = goalId === ONLY_POWER ? hasGoals(chosen) : targets.length > 0;
  const replacesTargets = mode === 'replace' && hasTargets && goalId !== CALCULATOR;

  const choosePower = (next: PowerSettings | undefined) => {
    setPower(next);
    if (!next && goalId === ONLY_POWER) setGoalId(PACKS);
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
          <Select label="Co ma powstawać" value={goalId} options={options} onChange={setGoalId} />
        </Field>
        {(goalId === PACKS || goal) && (
          <Field label="Ile każdego produktu na minutę">
            <NumberField label="Ile każdego produktu na minutę" value={perMinute} min={1} max={100_000} placeholder="Wpisz ilość" onChange={setPerMinute} onClear={() => setPerMinute(undefined)} />
          </Field>
        )}
        {goalId === PACKS ? (
          <PackPicker packs={packs} chosen={chosenPacks} onChange={setChosenPacks} />
        ) : (
          <div className={styles.goalItems}>
            {(goal?.items ?? targets.map(({ itemId }) => itemId)).map((itemId) => (
              <ItemIcon key={itemId} id={itemId} size={28} />
            ))}
          </div>
        )}
      </div>
      {!isReady && (
        <p className={styles.note}>
          {goalId === ONLY_POWER ? 'Wpisz moc elektrowni, aby ją narysować.' : 'Wybierz, co ma powstawać, i wpisz ile na minutę, aby narysować fabrykę.'}
        </p>
      )}
      <h3 className={styles.dialogPart}>Jak ułożyć</h3>
      <StylePicker
        busSide={draft.logistics.busSide}
        style={arrangement === 'MAIN_BUS' ? 'MAIN_BUS' : 'COMPACT'}
        onChange={(style) => setArrangement(style === 'MAIN_BUS' ? 'MAIN_BUS' : 'CHAIN')}
      />
      {arrangement === 'MAIN_BUS' && (
        <BusSidePicker
          side={draft.logistics.busSide}
          onChange={(busSide) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, busSide } }))}
        />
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
          {flooringsFor(draft, index).length > 0 && (
            <>
              <h3 className={styles.dialogPart}>Podłoże pod fabryką</h3>
              <FlooringPicker plan={draft} onChange={(flooringId) => setDraft((current) => ({ ...current, flooringId }))} />
              <p className={styles.note}>Trafi do blueprintu pod całą fabrykę. Liczbę sztuk pokaże okno eksportu.</p>
            </>
          )}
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
