import { TriangleAlert } from 'lucide-react';
import { Meter } from '../../components/Meter';
import { useGameIndex } from '../../hooks/useGameData';
import type { PlaceNeed } from '../../types/powerPlant';
import { formatInteger, formatPercent, formatPower } from '../../utils/format';
import { BuildingIcon } from '../world/BuildingIcon';
import styles from './powerPlant.module.css';

/** Below this the machines are clearly slower. */
const ENOUGH = 0.99;

/** What the factory needs, what it has, and which buildings take the most. */
export function NeedSummary({ need }: { need: PlaceNeed }) {
  const index = useGameIndex();
  const { fullWatts, usedWatts, busiestWatts, capacityWatts, missingWatts, satisfaction, consumers, sources, hasFreePower } = need;
  const nameOf = (id: string) => index.machines.get(id)?.name ?? index.itemName(id);
  const isSlowed = satisfaction < ENOUGH;
  return (
    <>
      <dl className={styles.totals}>
        <div className={styles.main}>
          <dt>Potrzebuje</dt>
          <dd>{formatPower(fullWatts)}</dd>
          <p>gdy wszystko pracuje naraz</p>
        </div>
        <div>
          <dt>Zużywa teraz</dt>
          <dd>{formatPower(usedWatts)}</dd>
          <p>{busiestWatts === undefined ? 'średnio' : `średnio, a najwięcej w ostatniej godzinie ${formatPower(busiestWatts)}`}</p>
        </div>
        <div>
          <dt>Masz w elektrowniach</dt>
          <dd>{formatPower(capacityWatts)}</dd>
          <p>{sources.length === 0 ? 'nic nie stoi' : sources.map(({ id, count }) => `${formatInteger(count)}× ${nameOf(id)}`).join(', ')}</p>
        </div>
        <div className={missingWatts > 0 ? styles.lacking : styles.enough}>
          <dt>{missingWatts > 0 ? 'Brakuje' : 'Zostaje'}</dt>
          <dd>{formatPower(missingWatts > 0 ? missingWatts : capacityWatts - fullWatts)}</dd>
          <p>{missingWatts > 0 ? 'do pełnej pracy fabryki' : 'prądu wystarczy na wszystko'}</p>
        </div>
      </dl>
      {hasFreePower && (
        <p className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          Fabrykę zasila teraz electric energy interface, czyli darmowy prąd z edytora lub trybu testowego. Nie liczę go jako elektrowni.
        </p>
      )}
      {isSlowed && (
        <p className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          {usedWatts < 0.8 * capacityWatts
            ? 'Maszynom brakuje prądu, chociaż elektrownie mogłyby dać więcej. Zanim dobudujesz nową, sprawdź, czy mają paliwo i wodę i czy są podłączone do słupów.'
            : `Maszyny dostają tylko ${formatPercent(Math.round(satisfaction * 100) / 100)} prądu, którego potrzebują, więc pracują wolniej.`}
        </p>
      )}
      <details className={styles.consumers} open>
        <summary>Co bierze prąd</summary>
        <ul>
          {consumers.map(({ id, count, watts, bursts }) => (
            <li key={id}>
              <BuildingIcon id={id} size={24} />
              <span>
                {count > 0 && `${formatInteger(count)}× `}
                {nameOf(id)}
                {bursts && <small>najwięcej, ile naraz wzięły</small>}
              </span>
              <Meter share={watts / fullWatts} label={nameOf(id)} />
              <b>{formatPower(watts)}</b>
            </li>
          ))}
        </ul>
      </details>
    </>
  );
}
