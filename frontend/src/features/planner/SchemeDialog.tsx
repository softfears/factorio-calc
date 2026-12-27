import { useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { LayoutArrangement } from '../../types/layout';
import type { PowerSettings, ProductionPlan } from '../../types/plan';
import { hasGoals } from '../../utils/plan';
import { PowerEditor } from '../power/PowerEditor';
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

/** Goal of a drawing with nothing but a power plant. */
const ONLY_POWER = 'power';
const DEFAULT_MEGAWATTS = 40;

interface SchemeDialogProps {
  replacesDrawing: boolean;
  onChoose: (plan: ProductionPlan, arrangement: LayoutArrangement) => void;
  onClose: () => void;
}

/** Chooses how to draw the whole factory; without targets in the plan it also asks what to make. */
export function SchemeDialog({ replacesDrawing, onChoose, onClose }: SchemeDialogProps) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const [arrangement, setArrangement] = useState<LayoutArrangement>('MAIN_BUS');
  const goals = starterGoals(plan.planetId).filter(({ items }) => items.every((id) => index.items.has(id)));
  const [goalId, setGoalId] = useState<string>(goals[0]?.id ?? '');
  const [perMinute, setPerMinute] = useState(goals[0]?.perMinute ?? DEFAULT_PACKS_PER_MINUTE);
  const [power, setPower] = useState(plan.power);

  const hasTargets = plan.targets.length > 0;
  const goal = goals.find(({ id }) => id === goalId);
  const isOnlyPower = !hasTargets && goalId === ONLY_POWER;
  const targets = hasTargets ? plan.targets : goal ? toTargets(goal.items, perMinute) : [];
  const chosen: ProductionPlan = { ...plan, targets, power };
  const chooseGoal = (id: string) => {
    setGoalId(id);
    setPerMinute(goals.find((candidate) => candidate.id === id)?.perMinute ?? DEFAULT_PACKS_PER_MINUTE);
    if (id === ONLY_POWER && power?.extraMegawatts === 0) setPower({ ...power, extraMegawatts: DEFAULT_MEGAWATTS });
  };
  const choosePower = (next: PowerSettings | undefined) => {
    setPower(next);
    if (!next && isOnlyPower) chooseGoal(goals[0]?.id ?? '');
  };
  const draw = () => {
    updatePlan({ targets, power });
    onChoose(chosen, arrangement);
    onClose();
  };

  return (
    <Dialog
      title="Schemat fabryki"
      onClose={onClose}
      width={760}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Anuluj
          </Button>
          <Button variant="primary" disabled={!hasGoals(chosen)} onClick={draw}>
            Narysuj
          </Button>
        </>
      }
    >
      <div className={styles.schemes}>
        {SCHEMES.map(({ id, name, text, sketch: Sketch }) => (
          <button key={id} type="button" className={styles.scheme} aria-pressed={id === arrangement} onClick={() => setArrangement(id)}>
            <Sketch />
            <b>{name}</b>
            <span>{text}</span>
          </button>
        ))}
      </div>
      <div className={styles.goal}>
        {!hasTargets && (goals.length > 0 || power) && (
          <>
            <Field label="Co ma powstawać">
              <Select label="Co ma powstawać" value={goalId} options={[...goals.map(({ id, name }) => ({ value: id, label: name })), ...(power ? [{ value: ONLY_POWER, label: 'Sama elektrownia' }] : [])]} onChange={chooseGoal} />
            </Field>
            {!isOnlyPower && (
              <Field label="Ile każdego produktu na minutę">
                <NumberField label="Ile każdego produktu na minutę" value={perMinute} min={1} max={100_000} onChange={setPerMinute} />
              </Field>
            )}
          </>
        )}
        <div className={styles.goalItems}>
          {hasTargets && <span>Cele z kalkulatora:</span>}
          {targets.map(({ itemId }) => (
            <ItemIcon key={itemId} id={itemId} size={28} />
          ))}
          {!hasTargets && goals.length === 0 && !power && <span>Najpierw dodaj produkt w kalkulatorze.</span>}
        </div>
      </div>
      <h3 className={styles.dialogPart}>Skąd prąd</h3>
      <PowerEditor plan={plan} power={power} onChange={choosePower} />
      {replacesDrawing && <p className={styles.note}>Nowy schemat zastąpi obecny rysunek. Poprzedni przywrócisz przyciskiem Cofnij.</p>}
    </Dialog>
  );
}
