import { FileUp, Globe, Trash2 } from 'lucide-react';
import { useRef, useState } from 'react';
import { Button, IconButton } from '../../components/Button';
import { ConfirmDialog } from '../../components/Dialog';
import { Meter } from '../../components/Meter';
import { Section } from '../../components/Section';
import { routeHref } from '../../hooks/useRoute';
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

function WorldRow({ world, onRemove }: { world: WorldStatus; onRemove: () => void }) {
  const { id, name, createdAt, stage, progress, problem } = world;
  return (
    <li className={styles.world}>
      <Globe size={20} aria-hidden />
      <div>
        {stage === 'DONE' ? <a href={routeHref('world', id)}>{name}</a> : <strong>{name}</strong>}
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

/** Takes a save of the game and lists the worlds read so far. */
export function WorldUpload() {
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
        <h1>Wgraj swoją bazę, oceń ją i rozbuduj</h1>
        <p>
          Aplikacja otworzy kopię zapisu w prawdziwym Factorio i przez 10 minut gry popatrzy, co robi każda maszyna. Potem powie, co hamuje
          fabrykę, da Ci blueprint całej bazy i pomoże ją rozbudować: o kolejne pakiety nauki albo o większą produkcję.
        </p>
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
      {add.error && <ErrorBanner error={add.error} />}
      {worlds.error && <ErrorBanner error={worlds.error} />}
      {worlds.data && worlds.data.length > 0 && (
        <Section title="Wgrane światy">
          <ul>
            {worlds.data.map((world) => (
              <WorldRow key={world.id} world={world} onRemove={() => setRemoved(world)} />
            ))}
          </ul>
        </Section>
      )}
      <details className={styles.explanation}>
        <summary>Grasz z modami?</summary>
        <p>
          Zapis z modami też się otworzy, ale bez budynków z modów, więc ocena będzie niepełna. Dokładny wynik da odczyt we własnej grze:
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
