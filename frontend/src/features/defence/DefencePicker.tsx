import { Ban, ShieldCheck } from 'lucide-react';
import { Field, NumberField, Segmented } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { Defence } from '../../types/gameData';
import type { DefenceSettings, DefenceStrength, ProductionPlan } from '../../types/plan';
import { cx } from '../../utils/classNames';
import { DEFAULT_MARGIN, defenceOf, defencesFor, hasDemolishers, LARGEST_MARGIN, SMALLEST_MARGIN } from '../../utils/defences';
import { formatNumber } from '../../utils/format';
import { carryItems, robotsOf } from '../../utils/robots';
import styles from '../logistics/BeltPicker.module.css';
import own from './DefencePicker.module.css';

/** What each building is in everyday words, and what it needs. */
const TEXTS: Record<string, string> = {
  'stone-wall': 'mur na dwa pola, z bramą na każdym boku',
  'land-mine': 'miny przed murem, wybuchają raz',
  'gun-turret': 'działko na magazynki',
  'laser-turret': 'laser, potrzebuje tylko prądu',
  'flamethrower-turret': 'miotacz ognia na ropę z rury',
  'artillery-turret': 'artyleria, strzela bardzo daleko',
  'rocket-turret': 'wyrzutnia rakiet',
  'tesla-turret': 'razi prądem kilku wrogów naraz',
  'railgun-turret': 'przebija wszystko na wprost, stoi w murze',
};
const STRENGTHS: { value: DefenceStrength; label: string }[] = [
  { value: 'LIGHT', label: 'Rzadko' },
  { value: 'NORMAL', label: 'Średnio' },
  { value: 'HEAVY', label: 'Gęsto' },
];
/** In trials against 80 biters and spitters in the real game these alone did not hold the ring. */
const NEEDS_COMPANY = new Set(['flamethrower-turret', 'railgun-turret']);
const ICON = 28;

function describe({ id, kind, range }: Defence) {
  const reach = kind === 'TURRET' && range ? `zasięg ${formatNumber(range)}` : undefined;
  return [TEXTS[id], reach].filter(Boolean).join(', ');
}

interface DefencePickerProps {
  plan: ProductionPlan;
  /** The user has not chosen yet, so going without is not marked either. */
  isUndecided?: boolean;
  onChange: (defence: DefenceSettings | undefined) => void;
}

/** Turrets, mines and walls that stand around the factory. Any of them can be combined. */
export function DefencePicker({ plan, isUndecided = false, onChange }: DefencePickerProps) {
  const index = useGameIndex();
  const offered = defencesFor(plan, index);
  const chosen = defenceOf(plan, index);
  const ids = chosen?.buildingIds ?? [];
  const change = (changes: Partial<DefenceSettings>) => {
    const next = { ...plan.defence, buildingIds: ids, ...changes };
    onChange(next.buildingIds.length > 0 ? next : undefined);
  };
  const turrets = offered.filter(({ id, kind }) => kind === 'TURRET' && ids.includes(id));
  const needsCompany = turrets.length > 0 && turrets.every(({ id }) => NEEDS_COMPANY.has(id));
  const isEverything = ids.length === offered.length;
  return (
    <>
      <div className={cx(styles.belts, styles.floorings)} role="group" aria-label="Obrona wokół fabryki">
        <button type="button" className={styles.belt} aria-pressed={ids.length === 0 && !isUndecided} onClick={() => onChange(undefined)}>
          <Ban size={ICON} aria-hidden />
          <span>
            <b>Bez obrony</b>
            <span>sama fabryka</span>
          </span>
        </button>
        <button type="button" className={styles.belt} aria-pressed={isEverything} onClick={() => change({ buildingIds: offered.map(({ id }) => id) })}>
          <ShieldCheck size={ICON} aria-hidden />
          <span>
            <b>Wszystko</b>
            <span>każdy rodzaj uzbrojenia</span>
          </span>
        </button>
        {offered.map((defence) => {
          const { id, name } = defence;
          const isChosen = ids.includes(id);
          return (
            <button
              key={id}
              type="button"
              className={styles.belt}
              aria-pressed={isChosen}
              onClick={() => change({ buildingIds: isChosen ? ids.filter((other) => other !== id) : [...ids, id] })}
            >
              <ItemIcon id={id} size={ICON} />
              <span>
                <b>{name}</b>
                <span>{describe(defence)}</span>
              </span>
            </button>
          );
        })}
      </div>
      {chosen && (
        <div className={own.details}>
          <div>
            <span className={own.label}>Jak gęsto</span>
            <Segmented label="Jak gęsto" value={chosen.strength ?? 'NORMAL'} options={STRENGTHS} onChange={(strength) => change({ strength })} />
          </div>
          <Field label="Wolne pola między fabryką a obroną">
            <NumberField
              label="Wolne pola między fabryką a obroną"
              value={chosen.margin ?? DEFAULT_MARGIN}
              min={SMALLEST_MARGIN}
              max={LARGEST_MARGIN}
              integer
              onChange={(margin) => change({ margin })}
            />
          </Field>
        </div>
      )}
      {turrets.some(({ ammoId }) => ammoId) && (
        <p className={own.note}>
          {carryItems(robotsOf(plan, index))
            ? 'Amunicję rozwiozą roboty: każda wieżyczka ma swoją skrzynię (requester chest), która sama ją zamawia. Potrzebna jest do tego technologia Logistic system.'
            : 'Amunicja dojedzie taśmą dookoła fabryki, a najdroższą włożysz sam do skrzyń przy wieżyczkach. Aby rozwoziły ją roboty, wybierz sieć logistyczną z transportem.'}
        </p>
      )}
      {needsCompany && <p className={own.note}>Sama ta broń przepuszcza część wrogów. Dołóż działka, lasery albo rakiety.</p>}
      {hasDemolishers(plan, index) && <p className={own.note}>Demolishera żaden mur nie zatrzyma. Najpewniej jest budować poza jego terytorium.</p>}
    </>
  );
}
