import type { ReactNode } from 'react';
import { ErrorBanner } from '../calculation/Messages';
import { useCalculationOf } from '../../hooks/useCalculation';
import { useGameIndex } from '../../hooks/useGameData';
import type { ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber, formatPercent, formatPower } from '../../utils/format';
import { isLaboratoryWork } from '../../utils/laboratoryWork';
import { withEntry } from '../../utils/plan';
import { RESEARCH, type ResearchCycle } from '../../utils/research';
import planner from '../planner/planner.module.css';
import { Equipment } from '../smelting/SmeltingEquipment';
import { LabPlacePicker } from './LabPlacePicker';
import { LabSchemePicker } from './LabSchemePicker';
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

function Choice({ name, text, isChosen, onChoose, children }: { name: string; text: string; isChosen: boolean; onChoose: () => void; children: ReactNode }) {
  return (
    <button type="button" className={planner.scheme} aria-pressed={isChosen} onClick={onChoose}>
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
  /** Lengths of the research cycle to choose from, the longest first. */
  cycles: ResearchCycle[];
  cycle: number;
  onChooseCycle: (seconds: number) => void;
  /** The complete factory, with the laboratories among its goals. */
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
  perMinute: number | undefined;
}

/** Whether the packs are used up on the spot, and by how many laboratories. */
export function LabPicker({ isOn, onToggle, ...laboratories }: LabPickerProps) {
  return (
    <>
      <div className={planner.schemes} role="group" aria-label="Laboratoria">
        <Choice
          name="Bez laboratoriów"
          text="Pakiety wychodzą z fabryki osobnymi taśmami. Sam decydujesz, gdzie je poprowadzić."
          isChosen={isOn === false} onChoose={() => onToggle(false)}>
          <Sketch hasLabs={false} />
        </Choice>
        <Choice
          name="Z laboratoriami"
          text="Pakiety łączą się na wspólnych taśmach, po dwa rodzaje na każdej, i jadą do bloku laboratoriów, który zużywa całe SPM."
          isChosen={isOn === true} onChoose={() => onToggle(true)}>
          <Sketch hasLabs />
        </Choice>
      </div>
      {isOn && <Laboratories {...laboratories} />}
    </>
  );
}

function Laboratories({ cycles, cycle, onChooseCycle, plan, onChange, perMinute }: Omit<LabPickerProps, 'isOn' | 'onToggle'>) {
  const index = useGameIndex();
  const { result, error, isUpdating } = useCalculationOf(plan);
  const step = result?.steps.find(({ recipeId }) => isLaboratoryWork(recipeId));
  const beacons = step?.setup?.beacons?.[0];
  const speed = index.dataset.labResearch;
  const level = speed ? (plan.researchLevels[speed.id] ?? 0) : 0;
  const isLevelKnown = speed !== undefined && plan.researchLevels[speed.id] !== undefined;
  const all = cycles[0]?.technologies ?? 0;
  const bonusOf = (at: number) => speed?.speedByLevel[at - 1] ?? 0;
  /** How many laboratories another choice would take. */
  const labsFor = (seconds: number, atLevel: number) =>
    step && Math.ceil((step.machinesRequired * seconds * (1 + bonusOf(level))) / (cycle * (1 + bonusOf(atLevel))) - 1e-6);
  const share = (step?.machineId && index.machines.get(step.machineId)?.ingredientShare) || 1;
  const research = step && perMinute !== undefined ? (perMinute * (1 + step.productivity)) / share : 0;
  return (
    <div className={styles.research}>
      <p className={cx(styles.numbers, isUpdating && styles.updating)} aria-live="polite">
        {step?.machineId && perMinute !== undefined ? (
          <>
            <strong>{formatInteger(step.machinesBuilt)}×</strong> {index.machineName(step.machineId)} ({formatPower(step.power.averageElectricWatts)}) zużyje{' '}
            {formatNumber(perMinute)} sztuk każdego pakietu na minutę. Jedno zużywa {formatNumber(perMinute / step.machinesRequired)} na minutę.
            {beacons && ` Do każdego sięga ${formatInteger(beacons.count)} beaconów.`}
            {level === 0 && !isLevelKnown && ' To liczba bez premii do szybkości: zaznacz niżej swój poziom, a będzie ich mniej.'}
            {research > perMinute * 1.001 && ` Z premiami produktywności da to badania warte ${formatNumber(research)} SPM.`}
          </>
        ) : (
          'Wybierz u góry pakiety i SPM, a zobaczysz liczbę laboratoriów.'
        )}
      </p>
      {error && <ErrorBanner error={error} />}
      {speed && (
        <div className={styles.placement}>
          <b>Który poziom {speed.name} masz zbadany</b>
          <div className={styles.cycles} role="group" aria-label={`Poziom: ${speed.name}`}>
            {[0, ...speed.speedByLevel.map((_, at) => at + 1)].map((at) => {
              const labs = labsFor(cycle, at);
              return (
                <button
                  key={at}
                  type="button"
                  className={styles.cycle}
                  aria-pressed={isLevelKnown && at === level}
                  onClick={() => onChange({ ...plan, researchLevels: withEntry(plan.researchLevels, speed.id, at) })}
                >
                  <b>{at === 0 ? 'żaden' : `${at} (+${formatPercent(bonusOf(at))})`}</b>
                  <span>
                    {formatNumber(cycle / (1 + bonusOf(at)))} s{labs !== undefined && `, ${formatInteger(labs)} lab.`}
                  </span>
                </button>
              );
            })}
          </div>
          <p className={styles.note}>
            Sekundy to czas jednego cyklu badania w laboratorium bez modułów. Każdy poziom go skraca, więc do tych samych pakietów wystarczy mniej laboratoriów. Gdy podasz za niski, część laboratoriów będzie stać bez pakietów.
          </p>
        </div>
      )}
      <div className={styles.placement}>
        <b>Na jak długi cykl badania</b>
        {cycles.length > 1 && (
          <div className={styles.cycles} role="group" aria-label="Długość cyklu badania">
            {cycles.map(({ seconds, technologies }) => (
              <button key={seconds} type="button" className={styles.cycle} aria-pressed={seconds === cycle} onClick={() => onChooseCycle(seconds)}>
                <b>{formatNumber(seconds)} s</b>
                <span>
                  {technologies === all ? 'każda technologia' : `${formatPercent(technologies / all)} technologii`}
                  {step && `, ${formatInteger(labsFor(seconds, level) ?? 0)} lab.`}
                </span>
              </button>
            ))}
          </div>
        )}
        <p className={styles.note}>
          Technologię wybierasz dopiero w grze. Każda ma swój czas cyklu, a im jest dłuższy, tym więcej laboratoriów potrzeba, żeby zużyć te same pakiety. Z góry wybrane jest 30 s, bo tyle ma większość technologii.
          {cycles.length > 1
            ? ' Przy technologii z dłuższym cyklem niż wybrany część pakietów poczeka na taśmach.'
            : ` Liczba laboratoriów jest policzona dla cyklu ${formatNumber(cycle)} s.`}
        </p>
      </div>
      <div className={styles.placement}>
        <b>Jak mają być ułożone</b>
        <LabSchemePicker plan={plan} onChange={onChange} />
      </div>
      <div className={styles.placement}>
        <b>Gdzie mają stać</b>
        <LabPlacePicker place={plan.laboratoryPlace} onChange={(laboratoryPlace) => onChange({ ...plan, laboratoryPlace })} />
        <p className={styles.note}>Taśmy z pakietami dopasują się do wyboru. W oknie „Przenieś do gry” możesz też przeciągnąć cały blok laboratoriów w dowolne miejsce.</p>
      </div>
      <Equipment
        title="Laboratoria"
        note="Wybór dotyczy każdego laboratorium. Moduły produktywności dają więcej badań z tych samych pakietów, ale zwalniają, więc laboratoriów przybywa."
        category={RESEARCH}
        hidesBeacons
        plan={plan}
        onChange={onChange}
      />
    </div>
  );
}
