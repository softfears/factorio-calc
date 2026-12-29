import type { ReactNode } from 'react';
import { useGameIndex } from '../../hooks/useGameData';
import type { LaboratoryScheme, ProductionPlan } from '../../types/plan';
import { modulesForBeacon } from '../../utils/equipment';
import { formatNumber } from '../../utils/format';
import { hasBeacons, RESEARCH, withBeaconModules, withLaboratoryScheme } from '../../utils/research';
import { chosenMachine } from '../../utils/smelting';
import { ModuleSlots } from '../equipment/ModuleSlots';
import styles from './research.module.css';

const LAB = 'var(--accent)';
const BEACON = '#6a5a8c';
const RED = '#b8545a';
const BLUE = '#4e8fa8';

type At = [x: number, y: number];

const Labs = ({ at }: { at: At[] }) => at.map(([x, y]) => <rect key={`${x}/${y}`} x={x} y={y} width="12" height="12" rx="1.5" fill={LAB} />);
const Beacons = ({ at }: { at: At[] }) => at.map(([x, y]) => <rect key={`${x}/${y}`} x={x} y={y} width="10" height="10" rx="5" fill={BEACON} />);
const Belts = ({ at, color, from = 4, to = 68 }: { at: number[]; color: string; from?: number; to?: number }) =>
  at.map((x) => <path key={x} d={`M${x} ${from}V${to}`} stroke={color} strokeWidth="3" />);
/** Inserters between laboratories. */
const Passing = ({ at }: { at: At[] }) => at.map(([x, y]) => <path key={`${x}/${y}`} d={`M${x} ${y}h5m-2 -2l2 2l-2 2`} stroke="currentColor" fill="none" />);

const grid = (xs: number[], ys: number[]): At[] => ys.flatMap((y) => xs.map((x): At => [x, y]));

interface Scheme {
  id: LaboratoryScheme;
  name: string;
  text: string;
  sketch: ReactNode;
}

const SCHEMES: Scheme[] = [
  {
    id: 'DIRECT',
    name: 'Każde przy taśmie',
    text: 'Każde laboratorium bierze wszystkie pakiety prosto z taśm. Najpewniejsze, ale zajmuje najwięcej miejsca.',
    sketch: (
      <>
        <Belts at={[14, 18, 78, 82]} color={RED} />
        <Belts at={[46, 50, 110, 114]} color={BLUE} />
        <Labs at={grid([26, 58, 90], [6, 22, 38, 54])} />
      </>
    ),
  },
  {
    id: 'PAIRS',
    name: 'Pary między taśmami',
    text: 'Dwa laboratoria obok siebie podają sobie pakiety podajnikami. Mniej taśm i miejsca.',
    sketch: (
      <>
        <Belts at={[14, 18, 110, 114]} color={RED} />
        <Belts at={[62, 66]} color={BLUE} />
        <Labs at={grid([24, 43, 73, 92], [6, 22, 38, 54])} />
        <Passing at={grid([37, 86], [12, 28, 44, 60])} />
      </>
    ),
  },
  {
    id: 'CHAINS',
    name: 'Łańcuchy po cztery',
    text: 'Pakiety przechodzą przez cztery laboratoria. Najmniej taśm, za to po starcie dłużej się rozpędza.',
    sketch: (
      <>
        <Belts at={[14, 18]} color={RED} />
        <Belts at={[110, 114]} color={BLUE} />
        <Labs at={grid([24, 47, 70, 93], [6, 22, 38, 54])} />
        <Passing at={grid([39, 62, 85], [12, 28, 44, 60])} />
      </>
    ),
  },
  {
    id: 'SHARED_BEACONS',
    name: 'Wspólne beacony',
    text: 'Rząd beaconów co dwa rzędy laboratoriów. Mało beaconów, każdy obsługuje kilka laboratoriów.',
    sketch: (
      <>
        <Belts at={[62, 66]} color={RED} />
        <Labs at={grid([20, 40, 76, 96], [16, 30, 58])} />
        <Beacons at={grid([16, 30, 44, 74, 88, 102], [3, 45])} />
      </>
    ),
  },
  {
    id: 'BEACON_ROWS',
    name: 'Rzędy beaconów',
    text: 'Beacony nad i pod każdym rzędem laboratoriów. Dużo szybsze laboratoria, więc jest ich kilka razy mniej.',
    sketch: (
      <>
        <Belts at={[62, 66]} color={RED} />
        <Labs at={grid([20, 40, 76, 96], [16, 44])} />
        <Beacons at={grid([16, 30, 44, 74, 88, 102], [3, 31, 59])} />
      </>
    ),
  },
  {
    id: 'BEACON_RING',
    name: 'Pierścienie beaconów',
    text: 'Każde laboratorium stoi samo w pierścieniu beaconów. Najszybsze laboratoria, ale najwięcej beaconów, prądu i miejsca.',
    sketch: (
      <>
        <Belts at={[36, 56, 72, 92]} color={RED} />
        <Labs at={[[40, 30], [76, 30]]} />
        <Beacons at={[...grid([23, 35, 47, 59, 71, 83, 95], [4, 58]), ...grid([23, 59, 95], [22, 40])]} />
      </>
    ),
  },
];

interface LabSchemePickerProps {
  plan: ProductionPlan;
  onChange: (plan: ProductionPlan) => void;
}

/** How the laboratories stand among their belts, after what players build, and what is in the beacons around them. */
export function LabSchemePicker({ plan, onChange }: LabSchemePickerProps) {
  const index = useGameIndex();
  const beacon = index.dataset.beacons[0];
  const laboratory = chosenMachine(plan, index, RESEARCH);
  const chosen = plan.laboratoryScheme ?? 'DIRECT';
  const modules = (laboratory && plan.machineSetups[laboratory.id]?.beacons?.[0]?.modules) ?? [];
  return (
    <>
      <div className={styles.labSchemes} role="group" aria-label="Jak mają być ułożone laboratoria">
        {SCHEMES.filter(({ id }) => !hasBeacons(id) || (beacon && laboratory?.acceptsBeacons)).map(({ id, name, text, sketch }) => (
          <button key={id} type="button" className={styles.place} aria-pressed={id === chosen} onClick={() => onChange(withLaboratoryScheme(plan, index, id))}>
            <svg viewBox="0 0 128 72" aria-hidden>
              {sketch}
            </svg>
            <b>{name}</b>
            <span>{text}</span>
          </button>
        ))}
      </div>
      {beacon && hasBeacons(chosen) && (
        <div className={styles.beacons}>
          <b>Moduły w każdym beaconie</b>
          <ModuleSlots
            slots={beacon.moduleSlots}
            allowed={modulesForBeacon(index.dataset.modules, beacon)}
            value={modules}
            level={plan.modules?.tier}
            onChange={(next) => onChange(withBeaconModules(plan, index, next))}
          />
          <p className={styles.note}>
            {modules.length === 0
              ? 'Puste beacony nic nie dają. Włóż moduły szybkości, a laboratoriów wystarczy mniej.'
              : 'Liczba laboratoriów dopasuje się do szybkości, którą dają te beacony.'}
            {` Jeden beacon pobiera ${formatNumber(beacon.powerWatts / 1000)} kW.`}
          </p>
        </div>
      )}
    </>
  );
}
