import { useState, type ReactNode } from 'react';
import { cx } from '../../utils/classNames';
import { parseNumber } from '../../utils/format';
import styles from './tools.module.css';

interface InlineNumberProps {
  value: number;
  label: string;
  integer?: boolean;
  onCommit: (value: number) => void;
  className?: string;
  children: ReactNode;
}

/** A number on the canvas that turns into a field when clicked. Enter accepts, Escape gives up. */
export function InlineNumber({ value, label, integer, onCommit, className, children }: InlineNumberProps) {
  const [draft, setDraft] = useState<string>();
  if (draft === undefined) {
    return (
      <button
        type="button"
        className={cx('nodrag', styles.inlineValue, className)}
        title={`${label}. Kliknij, aby zmienić`}
        onClick={() => setDraft(String(Number(value.toPrecision(6))).replace('.', ','))}
      >
        {children}
      </button>
    );
  }
  const number = parseNumber(draft);
  const isValid = number !== undefined && number > 0 && number <= 1e6 && (!integer || Number.isInteger(number));
  const finish = () => {
    if (isValid && number !== value) onCommit(number);
    setDraft(undefined);
  };
  return (
    <input
      className={cx('nodrag', 'nopan', styles.inlineInput)}
      aria-label={label}
      aria-invalid={!isValid}
      inputMode={integer ? 'numeric' : 'decimal'}
      autoFocus
      value={draft}
      onFocus={(event) => event.target.select()}
      onChange={(event) => setDraft(event.target.value)}
      onBlur={finish}
      onKeyDown={(event) => {
        event.stopPropagation();
        if (event.key === 'Enter') finish();
        if (event.key === 'Escape') setDraft(undefined);
      }}
    />
  );
}
