import { useId } from 'react';
import { Button } from '../../components/Button';
import type { MissingChoice } from './missingChoices';
import styles from './planner.module.css';

interface ConfirmChoicesProps {
  label: string;
  missing: MissingChoice[];
  onConfirm: () => void;
}

/** The main button of the dialog. Until everything is chosen, pointing at it lists what is missing and a click leads to the first such place. */
export function ConfirmChoices({ label, missing, onConfirm }: ConfirmChoicesProps) {
  const hintId = useId();
  const [first] = missing;
  if (!first) {
    return (
      <Button variant="primary" onClick={onConfirm}>
        {label}
      </Button>
    );
  }
  // A disabled button takes no focus, so the keyboard and touch would never reach the list.
  return (
    <span className={styles.confirm}>
      <Button variant="primary" aria-disabled aria-describedby={hintId} onClick={() => document.getElementById(first.part)?.scrollIntoView({ behavior: 'smooth' })}>
        {label}
      </Button>
      <span id={hintId} role="tooltip" className={styles.missing}>
        <b>Nie zaznaczono jeszcze:</b>
        {missing.map((choice) => (
          <span key={choice.label}>{choice.label}</span>
        ))}
      </span>
    </span>
  );
}
