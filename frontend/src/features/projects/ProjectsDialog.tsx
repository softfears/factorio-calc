import { Copy, Download, FolderOpen, History, Plus, Trash2, Upload } from 'lucide-react';
import { useRef, useState } from 'react';
import { Button, IconButton } from '../../components/Button';
import { ConfirmDialog, Dialog } from '../../components/Dialog';
import { useDatasets } from '../../hooks/useGameData';
import { useProjectActions, useProjectList } from '../../hooks/useProjects';
import { listDrafts, removeDraft, type Draft } from '../../stores/projectStorage';
import { useProjectStore } from '../../stores/projectStore';
import type { ProjectSummary } from '../../types/project';
import { formatDate, plural } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import styles from './projects.module.css';

type Pending = { title: string; text: string; label: string; danger?: boolean; run: () => void };

/** Saved projects with all operations on them. Leaving unsaved work asks first. */
export function ProjectsDialog({ onClose }: { onClose: () => void }) {
  const list = useProjectList(true);
  const datasets = useDatasets().data ?? [];
  const actions = useProjectActions();
  const { projectId, dirty, startNew, resume } = useProjectStore();
  const datasetId = useProjectStore((state) => state.plan.datasetId);
  const fileInput = useRef<HTMLInputElement>(null);
  const [drafts, setDrafts] = useState(listDrafts);
  const [pending, setPending] = useState<Pending>();

  const leaveCurrent = (run: () => void) => {
    if (!dirty) return run();
    setPending({
      title: 'Porzucić niezapisane zmiany?',
      text: 'Otwarty projekt ma zmiany, których nie zapisano. Po przejściu dalej nie da się ich odzyskać.',
      label: 'Porzuć zmiany',
      danger: true,
      run,
    });
  };
  const describeDraft = ({ startedAt, state }: Draft) => {
    const count = [state, ...state.otherFactories].reduce((sum, { plan }) => sum + plan.targets.length, 0);
    return `${count} ${plural(count, 'produkt', 'produkty', 'produktów')}, ${formatDate(startedAt)}`;
  };
  const describe = (project: ProjectSummary) => {
    const game = datasets.find((dataset) => dataset.id === project.datasetId)?.name ?? project.datasetId;
    const count = project.targets.length;
    return `${game}, ${count} ${plural(count, 'produkt', 'produkty', 'produktów')}, ${formatDate(project.updatedAt)}`;
  };

  return (
    <Dialog
      title="Projekty"
      onClose={onClose}
      width={720}
      footer={
        <>
          <input
            ref={fileInput}
            type="file"
            accept="application/json,.json"
            hidden
            onChange={(event) => {
              const file = event.target.files?.[0];
              event.target.value = '';
              if (file) leaveCurrent(() => actions.importFile.mutate(file, { onSuccess: onClose }));
            }}
          />
          <Button icon={Upload} onClick={() => fileInput.current?.click()}>
            Importuj JSON
          </Button>
          <Button
            variant="primary"
            icon={Plus}
            onClick={() =>
              leaveCurrent(() => {
                startNew(datasetId);
                onClose();
              })
            }
          >
            Nowy projekt
          </Button>
        </>
      }
    >
      {list.error && <ErrorBanner error={list.error} />}
      {list.isPending && <p className={styles.note}>Wczytuję listę…</p>}
      {list.data?.length === 0 && (
        <p className={styles.note}>Nie masz jeszcze zapisanych projektów. Otwarty projekt zapiszesz przyciskiem „Zapisz”.</p>
      )}
      <ul className={styles.list}>
        {list.data?.map((project) => (
          <li key={project.id} className={styles.project} aria-current={project.id === projectId}>
            <button
              type="button"
              className={styles.open}
              onClick={() => leaveCurrent(() => actions.open.mutate(project.id, { onSuccess: onClose }))}
            >
              <FolderOpen size={18} aria-hidden />
              <span>
                <span className={styles.name}>{project.name}</span>
                {project.description && <span className={styles.description}>{project.description}</span>}
                <span className={styles.note}>{describe(project)}</span>
              </span>
            </button>
            <IconButton icon={Copy} label={`Duplikuj „${project.name}”`} onClick={() => actions.duplicate.mutate(project.id)} />
            <IconButton
              icon={Download}
              label={`Eksportuj „${project.name}” do JSON`}
              onClick={() => actions.exportFile.mutate(project)}
            />
            <IconButton
              icon={Trash2}
              label={`Usuń „${project.name}”`}
              onClick={() =>
                setPending({
                  title: `Usunąć „${project.name}”?`,
                  text: 'Projekt zniknie na stałe z serwera. Aby zachować kopię, najpierw wyeksportuj go do JSON.',
                  label: 'Usuń projekt',
                  danger: true,
                  run: () => actions.remove.mutate(project.id),
                })
              }
            />
          </li>
        ))}
      </ul>
      {drafts.length > 0 && (
        <section>
          <h3 className={styles.drafts}>Niezapisana praca z tej przeglądarki</h3>
          <ul className={styles.list}>
            {drafts.map((draft) => (
              <li key={draft.id} className={styles.project}>
                <button
                  type="button"
                  className={styles.open}
                  onClick={() =>
                    leaveCurrent(() => {
                      resume(draft);
                      onClose();
                    })
                  }
                >
                  <History size={18} aria-hidden />
                  <span>
                    <span className={styles.name}>{draft.state.name}</span>
                    <span className={styles.note}>{describeDraft(draft)}</span>
                  </span>
                </button>
                <IconButton
                  icon={Trash2}
                  label={`Usuń niezapisaną pracę „${draft.state.name}”`}
                  onClick={() =>
                    setPending({
                      title: `Usunąć niezapisaną pracę „${draft.state.name}”?`,
                      text: 'Tej pracy nie ma na serwerze, więc po usunięciu nie da się jej odzyskać.',
                      label: 'Usuń',
                      danger: true,
                      run: () => {
                        removeDraft(draft.id);
                        setDrafts(listDrafts());
                      },
                    })
                  }
                />
              </li>
            ))}
          </ul>
        </section>
      )}
      {pending && (
        <ConfirmDialog
          title={pending.title}
          confirmLabel={pending.label}
          danger={pending.danger}
          onConfirm={pending.run}
          onClose={() => setPending(undefined)}
        >
          {pending.text}
        </ConfirmDialog>
      )}
    </Dialog>
  );
}
