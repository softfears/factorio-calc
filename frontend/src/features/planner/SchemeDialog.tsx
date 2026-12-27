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
import { hasGoals } from '../../utils/plan';
import { sciencePacksFor, usualPacks } from '../../utils/sciencePacks';
import { BeltPicker } from '../logistics/BeltPicker';
import { PowerEditor } from '../power/PowerEditor';
import { SmeltingEquipment } from '../smelting/SmeltingEquipment';
import { PackPicker } from './PackPicker';
import { SmeltingPicker } from './SmeltingPicker';
import styles from './planner.module.css';
import { DEFAULT_PACKS_PER_MINUTE, starterGoals, toTargets } from './starterGoals';

function BusSketch() {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      {[30, 36, 42, 48].map((y) => (
        <line key={y} x1="34" x2="196" y1={y} y2={y} stroke="var(--accent)" strokeWidth="3" />
      ))}
      <path d="M70 30V16M120 36V16M95 42V60M150 48V60M24 39H34" stroke="var(--text-muted)" strokeWidth="2" fill="none" />
      <g fill="var(--line-strong)">
        <rect x="4" y="28" width="20" height="22" rx="2" />
        <rect x="56" y="2" width="30" height="14" rx="2" />
        <rect x="106" y="2" width="30" height="14" rx="2" />
        <rect x="80" y="60" width="30" height="14" rx="2" />
        <rect x="135" y="60" width="30" height="14" rx="2" />
      </g>
    </svg>
  );
}

function ChainSketch() {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      <path d="M34 16H80M34 60H80M110 16C130 16 130 38 150 38M110 60C130 60 130 38 150 38M34 16C60 16 55 60 80 60" stroke="var(--accent)" strokeWidth="2" fill="none" />
      <g fill="var(--line-strong)">
        <rect x="4" y="8" width="30" height="16" rx="2" />
        <rect x="4" y="52" width="30" height="16" rx="2" />
        <rect x="80" y="8" width="30" height="16" rx="2" />
        <rect x="80" y="52" width="30" height="16" rx="2" />
        <rect x="150" y="30" width="30" height="16" rx="2" />
      </g>
    </svg>
  );
}

const SCHEMES: { id: LayoutArrangement; name: string; text: string; sketch: () => React.ReactNode }[] = [
  {
    id: 'MAIN_BUS',
    name: 'Main bus',
    text: 'Wspólne przedmioty płyną jedną magistralą, a bloki produkcji biorą z niej to, czego potrzebują. Najłatwiej ją rozbudować.',
    sketch: BusSketch,
  },
  {
    id: 'CHAIN',
    name: 'Łańcuch bezpośredni',
    text: 'Każdy etap łączy się wprost z następnym. Dobry dla osobnego bloku, który wytwarza jeden produkt.',
    sketch: ChainSketch,
  },
];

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

  const options = [
    { value: PACKS, label: 'Pakiety nauki' },
    ...goals.map(({ id, name }) => ({ value: id, label: name })),
    ...(hasTargets ? [{ value: CALCULATOR, label: 'Cele z kalkulatora' }] : []),
    ...(power ? [{ value: ONLY_POWER, label: 'Sama elektrownia' }] : []),
  ];
  const goal = goals.find(({ id }) => id === goalId);
  const wanted = packs.filter(({ itemId }) => chosenPacks.has(itemId));
  const items = goalId === PACKS ? wanted.map(({ itemId }) => itemId) : (goal?.items ?? []);
  const targets = goalId === CALCULATOR ? plan.targets : toTargets(items, perMinute);
  const name = goalId === PACKS ? `Pakiety: ${wanted.map((pack) => pack.name.toLowerCase()).join(', ')}` : options.find(({ value }) => value === goalId)?.label;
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
      <div className={styles.schemes}>
        {SCHEMES.map(({ id, name: title, text, sketch: Sketch }) => (
          <button key={id} type="button" className={styles.scheme} aria-pressed={id === arrangement} onClick={() => setArrangement(id)}>
            <Sketch />
            <b>{title}</b>
            <span>{text}</span>
          </button>
        ))}
      </div>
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
