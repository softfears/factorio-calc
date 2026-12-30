import { CircleCheck, LoaderCircle, Square, TriangleAlert, Undo2, Wrench } from 'lucide-react';
import { Button } from '../../components/Button';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import { useGameIndex } from '../../hooks/useGameData';
import type { useRepair } from '../../hooks/useRepair';
import type { Reinforcement } from '../../types/plan';
import type { RepairStatus } from '../../types/repair';
import { formatInteger, formatPercent } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { arrangementText, attemptText, hasReinforcement, outcomeText, sharesOf, stageText } from './repairTexts';
import styles from './blueprints.module.css';

type Repairing = ReturnType<typeof useRepair>;

/** How the factory differs from its plan. */
function Reinforced({ reinforcement }: { reinforcement: Reinforcement }) {
  const index = useGameIndex();
  const machines = sharesOf(reinforcement.machines);
  const belts = sharesOf(reinforcement.belts);
  return (
    <details className={styles.fixes}>
      <summary>Co jest zmienione</summary>
      {machines.length > 0 && (
        <>
          <p>Więcej maszyn:</p>
          <ul>
            {machines.map(([id, share]) => (
              <li key={id}>
                <RecipeIcon id={id} size={20} /> {index.recipeName(id)} <span className={styles.rate}>+{formatPercent(share)}</span>
              </li>
            ))}
          </ul>
        </>
      )}
      {belts.length > 0 && (
        <>
          <p>Więcej miejsca na taśmach:</p>
          <ul>
            {belts.map(([id, share]) => (
              <li key={id}>
                <ItemIcon id={id} size={20} /> {index.itemName(id)} <span className={styles.rate}>+{formatPercent(share)}</span>
              </li>
            ))}
          </ul>
        </>
      )}
    </details>
  );
}

function Attempts({ attempts }: Pick<RepairStatus, 'attempts'>) {
  if (attempts.length === 0) return null;
  return (
    <ol className={styles.attempts}>
      {attempts.map((attempt, at) => (
        <li key={at}>
          {at === 0 ? 'Fabryka przed naprawą' : `Poprawka ${at}`}: {attemptText(attempt)}
        </li>
      ))}
    </ol>
  );
}

/** A repair that is going on. */
export function RepairProgress({ repairing: { status, stop, isOther } }: { repairing: Repairing }) {
  const current = status.data;
  const isLeftOver = isOther && current?.stage === 'DONE';
  const played = current?.stage === 'PLAYING' ? current.trial : undefined;
  return (
    <div className={styles.trialRun} role="status">
      <div className={styles.trialHead}>
        <strong className={styles.repairStage}>
          {isLeftOver ? <CircleCheck size={18} aria-hidden /> : <LoaderCircle size={18} aria-hidden className={styles.turning} />}
          {isLeftOver ? 'Naprawa skończona, ale dla innych ustawień' : current ? stageText(current) : 'Zaczynam naprawę'}
        </strong>
        <Button icon={Square} disabled={stop.isPending} onClick={() => stop.mutate()}>
          {isLeftOver ? 'Odrzuć' : 'Przerwij naprawę'}
        </Button>
      </div>
      {isOther && <p className={styles.hint}>Ta naprawa dotyczy fabryki z ustawieniami sprzed zmiany. Gdy ustawisz je tak jak wtedy, blueprint podmieni się na poprawiony.</p>}
      {current && <Meter share={current.attempts.length / current.mostAttempts} label="Wypróbowane wersje fabryki" />}
      {current && <Attempts attempts={current.attempts} />}
      {!isLeftOver && <p className={styles.hint}>
        {played && played.minutes > 0 ? `W tej wersji minęło ${formatInteger(played.minutes)} min gry. ` : ''}
        Program dokłada maszyny i taśmy tam, gdzie brakuje, buduje fabrykę od nowa i sprawdza ją w grze, aż zadziała. Zwykła fabryka zajmuje kilka minut, a bardzo duża nawet godzinę. Możesz w tym czasie zamknąć to okno.
      </p>}
    </div>
  );
}

interface RepairedProps {
  repairing: Repairing;
  /** Whether the factory is still the one that the repair has left. */
  isCurrent: boolean;
  reinforcement: Reinforcement | undefined;
  onUndo: () => void;
}

/** What came of the last repair, and what the factory still has from an earlier one. */
export function Repaired({ repairing: { repair, status }, isCurrent, reinforcement, onUndo }: RepairedProps) {
  const finished = isCurrent ? repair?.finished : undefined;
  const outcome = finished?.outcome;
  const failed = !repair?.finished && status.data?.stage === 'FAILED' ? status.data : undefined;
  const isFixed = hasReinforcement(reinforcement);
  const arrangement = repair && outcome?.isBetter ? arrangementText(repair.before, outcome.changes) : undefined;
  if (!outcome && !failed && !isFixed) return null;
  return (
    <div className={styles.repaired}>
      {failed && (
        <p className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          <span>{failed.problem}</span>
        </p>
      )}
      {outcome && (
        <p className={outcome.works ? styles.passed : styles.warning}>
          {outcome.works ? <CircleCheck size={18} aria-hidden /> : <TriangleAlert size={16} aria-hidden />}
          <span>
            {outcomeText(outcome)} {arrangement}
          </span>
        </p>
      )}
      {finished && !outcome?.works && <Attempts attempts={finished.attempts} />}
      {!outcome && isFixed && <p>Ten blueprint ma poprawki z wcześniejszej naprawy.</p>}
      {isFixed && <Reinforced reinforcement={reinforcement} />}
      {(isFixed || arrangement) && (
        <Button variant="ghost" icon={Undo2} onClick={onUndo}>
          Cofnij naprawę
        </Button>
      )}
    </div>
  );
}

/** The way to a repair, shown when something is wrong. */
export function RepairOffer({ isPending, onStart }: { isPending: boolean; onStart: () => void }) {
  return (
    <div className={styles.repairOffer}>
      <Button variant="primary" icon={Wrench} disabled={isPending} onClick={onStart}>
        Napraw fabrykę
      </Button>
      <p className={styles.hint}>
        Program sam poprawi te miejsca, zbuduje fabrykę od nowa i sprawdzi ją jeszcze raz. Powtarza to, aż zadziała, i podmienia blueprint na poprawiony.
      </p>
    </div>
  );
}

export function RepairErrors({ repairing: { status, repair, error } }: { repairing: Repairing }) {
  const lost = repair && !repair.finished ? status.error : null;
  const shown = error ?? lost;
  return shown ? <ErrorBanner error={shown} /> : null;
}
