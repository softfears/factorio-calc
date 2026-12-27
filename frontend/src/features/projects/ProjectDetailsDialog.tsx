import { useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, fieldStyles } from '../../components/fields';
import { useProjectStore } from '../../stores/projectStore';
import styles from './projects.module.css';

export function ProjectDetailsDialog({ onClose }: { onClose: () => void }) {
  const project = useProjectStore();
  const [name, setName] = useState(project.name);
  const [description, setDescription] = useState(project.description ?? '');
  const submit = () => {
    project.describe(name.trim(), description.trim());
    onClose();
  };
  return (
    <Dialog
      title="Nazwa i opis projektu"
      onClose={onClose}
      width={480}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Anuluj
          </Button>
          <Button variant="primary" disabled={name.trim() === ''} onClick={submit}>
            Zastosuj
          </Button>
        </>
      }
    >
      <form
        className={styles.form}
        onSubmit={(event) => {
          event.preventDefault();
          if (name.trim() !== '') submit();
        }}
      >
        <Field label="Nazwa">
          <input
            className={fieldStyles.input}
            aria-label="Nazwa"
            value={name}
            maxLength={120}
            autoFocus
            onChange={(event) => setName(event.target.value)}
          />
        </Field>
        <Field label="Opis">
          <textarea
            className={fieldStyles.input}
            aria-label="Opis"
            rows={5}
            value={description}
            maxLength={2000}
            onChange={(event) => setDescription(event.target.value)}
          />
        </Field>
      </form>
    </Dialog>
  );
}
