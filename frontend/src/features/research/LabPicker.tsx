import { useState, type ReactNode } from 'react';
import { ErrorBanner } from '../calculation/Messages';
import { Button } from '../../components/Button';
import { NumberField, SettingRow } from '../../components/fields';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { Recipe } from '../../types/gameData';
import type { ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { formatDuration, formatInteger, formatNumber, formatPercent, formatPower, plural } from '../../utils/format';
import { withEntry } from '../../utils/plan';
import { nextTiers, RESEARCH } from '../../utils/research';
import planner from '../planner/planner.module.css';
import { RecipePicker } from '../recipes/RecipePicker';
import { Equipment } from '../smelting/SmeltingEquipment';
import { LabPlacePicker } from './LabPlacePicker';
import styles from './research.module.css';

const PACK_COLORS = ['#b8545a', '#6d9a4c', '#4e8fa8', '#8a62a3'];

/** Science pack blocks whose belts either leave the factory or meet in pairs on the way to laboratories. */
function Sketch({ hasLabs }: { hasLabs: boolean }) {
  return (
    <svg viewBox="0 0 200 76" aria-hidden>
      {PACK_COLORS.map((color, at) => {
        const y = 11 + at * 18;
        const pairY = 29 + Math.floor(at / 2) * 18 + (at % 2) * 3;
        const path = hasLabs ? `M44 ${y}H${62 + (at % 2) * 8}V${pairY}H120` : `M44 ${y}H172l-6 -4m6 4l-6 4`;
        return (
          <g key={color}>
            <path d={path} stroke={color} strokeWidth="3" fill="none" />
            <rect x="14" y={y - 6} width="30" height="12" rx="2" fill="var(--line-strong)" />
          </g>
        );
      })}
      {hasLabs &&
        Array.from({ length: 6 }, (_, at) => (
          <g key={at} transform={`translate(${126 + (at % 3) * 22} ${17 + Math.floor(at / 3) * 22})`}>
            <rect width="19" height="19" rx="2" fill="var(--line-strong)" />
            <circle cx="9.5" cy="9.5" r="5" fill="var(--accent)" />
          </g>
        ))}
    </svg>
  );
}

function Choice({ name, text, isChosen, onChoose, isDisabled, children }: { name: string; text: string; isChosen: boolean; onChoose: () => void; isDisabled?: boolean; children: ReactNode }) {
  return (
    <button type="button" className={cx(planner.scheme, isDisabled && styles.disabled)} aria-pressed={isChosen} disabled={isDisabled} onClick={onChoose}>
      {children}
      <b>{name}</b>
      <span>{text}</span>
    </button>
  );
}

interface LabPickerProps {
  /** Undefined until the user chooses. */
  isOn: boolean | undefined;
  onToggle: (isOn: boolean) => void;
  /** Technologies that the chosen packs are enough for, the most useful first. */
  technologies: Recipe[];
  /** Science packs that the factory makes. */
  packs: ReadonlySet<string>;
  /** Researched in the laboratories; nothing until the user chooses. */
  technology: Recipe | undefined;
  onChoose: (technologyId: string) => void;
  /** The complete factory, with the research among its goals. */
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
  perMinute: number | undefined;
}

/** Whether the packs are used up on the spot, and by what research. */
export function LabPicker({ isOn, onToggle, technologies, packs, technology, onChoose, plan, onChange, perMinute }: LabPickerProps) {
  const canResearch = technologies.length > 0;
  return (
    <>
      <div className={planner.schemes} role="group" aria-label="Laboratoria i badania">
        <Choice
          name="Bez laboratoriów"
          text="Pakiety wychodzą z fabryki osobnymi taśmami. Sam decydujesz, gdzie je poprowadzić."
          isChosen={isOn === false || !canResearch} onChoose={() => onToggle(false)}>
          <Sketch hasLabs={false} />
        </Choice>
        <Choice
          name="Z laboratoriami"
          text="Pakiety łączą się na wspólnych taśmach, po dwa rodzaje na każdej, i jadą prosto do laboratoriów, które badają kolejne technologie."
          isChosen={isOn === true && canResearch} isDisabled={!canResearch} onChoose={() => onToggle(true)}>
          <Sketch hasLabs />
        </Choice>
      </div>
      {!canResearch && <p className={styles.note}>Żadna technologia nie obejdzie się samymi wybranymi pakietami. Dodaj kolejny pakiet, aby postawić laboratoria.</p>}
      {isOn && canResearch && !technology && <Suggestions {...{ technologies, packs, onChoose }} />}
      {isOn && technology && <Research {...{ technologies, technology, onChoose, plan, onChange, perMinute }} />}
    </>
  );
}

/** The way to the next packs at a glance, everything else in the full list. */
function Suggestions({ technologies, packs, onChoose }: Pick<LabPickerProps, 'technologies' | 'packs' | 'onChoose'>) {
  const [isPicking, setIsPicking] = useState(false);
  const next = nextTiers(technologies, packs);
  return (
    <div className={styles.research}>
      <p className={styles.note}>{next.length > 0 ? 'Co mają badać laboratoria? Te technologie otwierają następne pakiety:' : 'Co mają badać laboratoria?'}</p>
      <div className={styles.suggestions}>
        {next.map(({ id, name }) => (
          <Button key={id} onClick={() => onChoose(id)}>
            <RecipeIcon id={id} size={24} /> {name}
          </Button>
        ))}
        <Button onClick={() => setIsPicking(true)}>{next.length > 0 ? 'Inna technologia' : 'Wybierz technologię'}</Button>
      </div>
      {isPicking && <RecipePicker title="Co badać?" recipes={technologies} onPick={onChoose} onClose={() => setIsPicking(false)} />}
    </div>
  );
}

function Research({ technologies, technology, onChoose, plan, onChange, perMinute }: Omit<LabPickerProps, 'isOn' | 'onToggle' | 'packs' | 'technology'> & { technology: Recipe }) {
  const index = useGameIndex();
  const [isPicking, setIsPicking] = useState(false);
  const { result, error, isUpdating } = useCalculationOf(plan);
  const step = result?.steps.find(({ recipeId }) => recipeId === technology.id);
  const { units = 0, endless, unlocks = [] } = technology.research ?? {};
  const speed = index.dataset.labResearch;
  const pack = step?.inputs[0];
  const packsPerMinute = pack && pack.perSecond * 60;
  const planned = (perMinute ?? 0) * (technology.ingredients.find(({ item }) => item === pack?.itemId)?.amount ?? 1);
  const isEased = packsPerMinute !== undefined && !isUpdating && packsPerMinute < planned * 0.999;
  const level = speed ? (plan.researchLevels[speed.id] ?? 0) : 0;
  return (
    <div className={styles.research}>
      <div className={styles.technology}>
        <RecipeIcon id={technology.id} size={40} />
        <div>
          <b>{technology.name}</b>
          <span className={styles.packs}>
            {technology.ingredients.map(({ item, amount }) => (
              <span key={item} title={index.itemName(item)}>
                <ItemIcon id={item} size={22} />
                {amount !== 1 && `${formatNumber(amount)}×`}
              </span>
            ))}
          </span>
          {unlocks.length > 0 && <span className={styles.note}>Otwiera: {unlocks.map((id) => index.itemName(id)).join(', ')}</span>}
        </div>
        <Button onClick={() => setIsPicking(true)}>Zmień technologię</Button>
      </div>
      <p className={cx(styles.numbers, isUpdating && styles.updating)} aria-live="polite">
        {step?.machineId && (
          <>
            <strong>{formatInteger(step.machinesBuilt)}×</strong> {index.machineName(step.machineId)} ({formatPower(step.power.averageElectricWatts)}).{' '}
          </>
        )}
        {perMinute === undefined ? (
          'Wybierz u góry SPM, a zobaczysz liczbę laboratoriów i czas badania.'
        ) : (
          <>
            {formatInteger(units)} {plural(units, 'jednostka', 'jednostki', 'jednostek')} badania przy {formatNumber(perMinute)} na minutę zajmie{' '}
            <strong>{formatDuration((units / perMinute) * 60)}</strong>
            {endless && ' (pierwszy poziom, każdy następny trwa dłużej)'}.
            {isEased && ` Dzięki premiom laboratoriów wystarczy ${formatNumber(packsPerMinute)} sztuk każdego pakietu na minutę.`}
          </>
        )}
      </p>
      {error && <ErrorBanner error={error} />}
      <div className={styles.placement}>
        <b>Gdzie mają stać</b>
        <LabPlacePicker place={plan.laboratoryPlace} onChange={(laboratoryPlace) => onChange({ ...plan, laboratoryPlace })} />
        <p className={styles.note}>Taśmy z pakietami dopasują się do wyboru. W oknie „Przenieś do gry” możesz też przeciągnąć cały blok laboratoriów w dowolne miejsce.</p>
      </div>
      <Equipment
        title="Laboratoria"
        note="Wybór dotyczy każdego laboratorium. Moduły produktywności dają więcej badań z tych samych pakietów."
        category={RESEARCH}
        plan={plan}
        onChange={onChange}
      />
      {speed && (
        <SettingRow
          label={speed.name}
          hint={`Poziom, który masz już zbadany w grze. Szybkość laboratoriów: +${formatPercent(speed.speedByLevel[level - 1] ?? 0)}`}
        >
          <NumberField
            label={`Poziom: ${speed.name}`}
            value={level}
            max={speed.speedByLevel.length}
            integer
            onChange={(next) => onChange({ ...plan, researchLevels: withEntry(plan.researchLevels, speed.id, next || undefined) })}
          />
        </SettingRow>
      )}
      <p className={styles.note}>
        Pakiety jadą wspólnymi taśmami, po dwa rodzaje na taśmie. W grze możesz potem zbadać każdą technologię, która używa tych pakietów, bez
        przebudowy.
      </p>
      {isPicking && (
        <RecipePicker
          title="Co badać?"
          recipes={technologies}
          selectedId={technology.id}
          onPick={onChoose}
          onClose={() => setIsPicking(false)}
        />
      )}
    </div>
  );
}
