import { Undo2 } from 'lucide-react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { formatInteger, formatPower, plural } from '../../utils/format';
import type { Change, OptimizationReport, StageChange } from '../../utils/optimizationReport';
import styles from './optimization.module.css';

const SHOWN_AT_ONCE = 8;

function verdict({ targets, machines }: OptimizationReport): string {
  const { before, after, total } = targets;
  if (total === 0) {
    return 'Fabryka nie ma celów, więc każda maszyna na końcu linii ma pracować bez przerwy. Gdy podasz cele, zwykle wystarczy mniej maszyn.';
  }
  const goals = `${formatInteger(total)} ${plural(total, 'celu', 'celów', 'celów')}`;
  if (after < total) return `Fabryka osiąga ${formatInteger(after)} z ${goals}, a przed zmianą ${formatInteger(before)}.`;
  if (before < total) return `Fabryka osiąga teraz wszystkie cele, a wcześniej ${formatInteger(before)} z ${goals}.`;
  if (machines.after > machines.before) {
    return 'Cele były osiągnięte już wcześniej i nadal są. Dołożone maszyny to zapas: fabryka zwykle szybciej się rozpędza, ale nie zrobi więcej, niż wymagają cele.';
  }
  return 'Cele były osiągnięte już wcześniej i nadal są.';
}

function Row({ label, change, format }: { label: string; change: Change; format: (value: number) => string }) {
  return (
    <div className={styles.total}>
      <span>{label}</span>
      <span>
        {format(change.before)} → <b>{format(change.after)}</b>
      </span>
    </div>
  );
}

function Stages({ title, note, stages }: { title: string; note: string; stages: StageChange[] }) {
  const index = useGameIndex();
  if (stages.length === 0) return null;
  const row = ({ recipeId, before, after }: StageChange) => (
    <li key={recipeId} className={styles.stage}>
      <RecipeIcon id={recipeId} size={24} />
      <span>{index.recipeName(recipeId)}</span>
      <span>
        {formatInteger(before)} → <b>{formatInteger(after)}</b>
      </span>
    </li>
  );
  const rest = stages.slice(SHOWN_AT_ONCE);
  return (
    <section className={styles.part}>
      <h3>{title}</h3>
      <p className={styles.note}>{note}</p>
      <ul>{stages.slice(0, SHOWN_AT_ONCE).map(row)}</ul>
      {rest.length > 0 && (
        <details>
          <summary>{`Pokaż pozostałe (${formatInteger(rest.length)})`}</summary>
          <ul>{rest.map(row)}</ul>
        </details>
      )}
    </section>
  );
}

interface OptimizationDialogProps {
  report: OptimizationReport;
  onUndo: () => void;
  onClose: () => void;
}

/** Says after an optimization what got better and what it costs, so that nothing changes behind the player's back. */
export function OptimizationDialog({ report, onUndo, onClose }: OptimizationDialogProps) {
  const { added, removed, machines, lines, peakWatts, conflicts } = report;
  return (
    <Dialog
      title="Co zmieniło dopasowanie"
      width={added.length > 0 && removed.length > 0 ? 860 : 560}
      onClose={onClose}
      footer={
        <>
          <Button variant="ghost" icon={Undo2} onClick={onUndo}>
            Cofnij zmiany
          </Button>
          <Button variant="primary" data-autofocus onClick={onClose}>
            Zostaw
          </Button>
        </>
      }
    >
      <div className={styles.report}>
        <p>{verdict(report)}</p>
        {conflicts.length > 0 && (
          <ul className={styles.conflicts}>
            {conflicts.map((message) => (
              <li key={message}>{message}</li>
            ))}
          </ul>
        )}
        <div className={styles.totals}>
          <Row label="Maszyny" change={machines} format={formatInteger} />
          <Row label="Linie taśm i rur" change={lines} format={formatInteger} />
          <Row label="Największy pobór mocy" change={peakWatts} format={formatPower} />
        </div>
        <div className={styles.stages}>
          <Stages title="Dołożono" note="Te etapy nie nadążały albo nie miały zapasu." stages={added} />
          <Stages
            title="Zabrano"
            note="Do celów wystarczy mniej. Kłódka na elemencie zatrzymuje jego liczbę maszyn, a tych oznaczonych jako zbudowane program nie zabiera."
            stages={removed}
          />
        </div>
      </div>
    </Dialog>
  );
}
