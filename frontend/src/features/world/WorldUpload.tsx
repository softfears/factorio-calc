import { FileUp, Globe, Trash2 } from 'lucide-react';
import { useRef, useState, type ReactNode } from 'react';
import { Button, IconButton } from '../../components/Button';
import { ConfirmDialog } from '../../components/Dialog';
import { Meter } from '../../components/Meter';
import { Section } from '../../components/Section';
import { routeHref, type Route } from '../../hooks/useRoute';
import { isBeingRead, useWorldActions, useWorlds } from '../../hooks/useWorlds';
import type { WorldStage, WorldStatus } from '../../types/world';
import { cx } from '../../utils/classNames';
import { formatDate, formatPercent } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { ExportModHelp } from './ExportModHelp';
import styles from './world.module.css';

const STAGES: Record<WorldStage, string> = {
  WAITING: 'Czeka na swoją kolej',
  DOWNLOADING_GAME: 'Pobieram Factorio w wersji tego świata. Dzieje się to raz dla każdej wersji.',
  OPENING: 'Otwieram świat w Factorio',
  WATCHING: 'Obserwuję fabrykę przez 10 minut gry',
  DONE: 'Gotowe',
  FAILED: 'Nie udało się odczytać świata',
};

function WorldRow({ world, route, onRemove }: { world: WorldStatus; route: Route; onRemove: () => void }) {
  const { id, name, createdAt, stage, progress, problem } = world;
  return (
    <li className={styles.world}>
      <Globe size={20} aria-hidden />
      <div>
        {stage === 'DONE' ? <a href={routeHref(route, id)}>{name}</a> : <strong>{name}</strong>}
        <div className={cx(styles.muted, stage === 'FAILED' && styles.failed)} role="status">
          {stage === 'DONE' ? formatDate(createdAt) : (problem ?? STAGES[stage])}
          {progress !== undefined && ` (${formatPercent(Math.round(progress * 100) / 100)})`}
        </div>
        {isBeingRead(world) && progress !== undefined && <Meter share={progress} label={STAGES[stage]} />}
      </div>
      <IconButton icon={Trash2} label={`Usuń ${name}`} onClick={onRemove} />
    </li>
  );
}

interface WorldUploadProps {
  title: string;
  /** What happens with the save. */
  children: ReactNode;
  /** Tab that opens a world from the list. */
  route: Route;
  /** Another way to start, under the button. */
  otherWay?: ReactNode;
}

/** Takes a save of the game and lists the worlds read so far. */
export function WorldUpload({ title, children, route, otherWay }: WorldUploadProps) {
  const worlds = useWorlds();
  const { add, remove } = useWorldActions();
  const input = useRef<HTMLInputElement>(null);
  const [isOver, setIsOver] = useState(false);
  const [removed, setRemoved] = useState<WorldStatus>();
  const send = (files: FileList | null) => {
    const file = files?.[0];
    if (file && !add.isPending) add.mutate(file);
  };

  return (
    <>
      <div
        className={cx(styles.drop, isOver && styles.over)}
        onDragOver={(event) => {
          event.preventDefault();
          setIsOver(true);
        }}
        onDragLeave={() => setIsOver(false)}
        onDrop={(event) => {
          event.preventDefault();
          setIsOver(false);
          send(event.dataTransfer.files);
        }}
      >
        <h1>{title}</h1>
        <p>{children}</p>
        <Button variant="primary" icon={FileUp} disabled={add.isPending} onClick={() => input.current?.click()}>
          {add.isPending ? 'Wysyłam…' : 'Wybierz zapis gry'}
        </Button>
        <p className={styles.muted}>
          Albo przeciągnij go tutaj. Zapisy to pliki .zip w folderze <code>%APPDATA%\Factorio\saves</code>. Oryginał się nie zmieni.
        </p>
        <input
          ref={input}
          type="file"
          accept=".zip,.json"
          aria-label="Zapis gry"
          hidden
          onChange={(event) => {
            send(event.target.files);
            event.target.value = '';
          }}
        />
      </div>
      {otherWay}
      {add.error && <ErrorBanner error={add.error} />}
      {worlds.error && <ErrorBanner error={worlds.error} />}
      {worlds.data && worlds.data.length > 0 && (
        <Section title="Wgrane światy">
          <ul>
            {worlds.data.map((world) => (
              <WorldRow key={world.id} world={world} route={route} onRemove={() => setRemoved(world)} />
            ))}
          </ul>
        </Section>
      )}
      <details className={styles.explanation}>
        <summary>Grasz z modami?</summary>
        <p>
          Zapis z modami też się otworzy, ale bez budynków z modów, więc wynik będzie niepełny. Dokładny wynik da odczyt we własnej grze:
        </p>
        <ExportModHelp />
      </details>
      {removed && (
        <ConfirmDialog
          title={`Usunąć „${removed.name}”?`}
          confirmLabel="Usuń"
          danger
          onConfirm={() => remove.mutate(removed.id)}
          onClose={() => setRemoved(undefined)}
        >
          Zniknie ocena w tej aplikacji. Zapis gry na dysku zostanie.
        </ConfirmDialog>
      )}
    </>
  );
}
