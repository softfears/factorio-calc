import { Search } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { cx } from '../utils/classNames';
import { parseNumber } from '../utils/format';
import styles from './fields.module.css';

interface NumberFieldProps {
  value: number | undefined;
  onChange: (value: number) => void;
  /** Called when the text is cleared; without it an empty field returns to the last value. */
  onClear?: () => void;
  label: string;
  min?: number;
  max?: number;
  integer?: boolean;
  placeholder?: string;
  autoFocus?: boolean;
  className?: string;
}

/** Text that is not a valid number stays local and is marked, so a half-typed value never reaches the plan. */
export function NumberField({
  value,
  onChange,
  onClear,
  label,
  min = 0,
  max = 1e9,
  integer = false,
  placeholder,
  autoFocus,
  className,
}: NumberFieldProps) {
  const [draft, setDraft] = useState<string>();
  const accept = (text: string): number | undefined => {
    const number = parseNumber(text);
    const valid = number !== undefined && number >= min && number <= max && (!integer || Number.isInteger(number));
    return valid ? number : undefined;
  };
  const shown = draft ?? (value === undefined ? '' : String(Number(value.toPrecision(10))).replace('.', ','));
  const invalid = draft !== undefined && draft !== '' && accept(draft) === undefined;
  return (
    <input
      className={cx(styles.input, styles.number, className)}
      inputMode={integer ? 'numeric' : 'decimal'}
      aria-label={label}
      aria-invalid={invalid}
      title={invalid ? `Dozwolone wartości: od ${min} do ${max}${integer ? ', bez ułamków' : ''}` : undefined}
      placeholder={placeholder}
      autoFocus={autoFocus}
      data-autofocus={autoFocus || undefined}
      value={shown}
      onChange={(event) => {
        const text = event.target.value;
        setDraft(text);
        const number = accept(text);
        if (number !== undefined) onChange(number);
        else if (text === '') onClear?.();
      }}
      onFocus={(event) => event.target.select()}
      onBlur={() => setDraft(undefined)}
    />
  );
}

interface SearchFieldProps {
  value: string;
  onChange: (value: string) => void;
  placeholder: string;
  autoFocus?: boolean;
  className?: string;
}

export function SearchField({ value, onChange, placeholder, autoFocus, className }: SearchFieldProps) {
  return (
    <div className={cx(styles.search, className)}>
      <Search size={16} aria-hidden />
      <input
        className={styles.input}
        type="search"
        value={value}
        placeholder={placeholder}
        aria-label={placeholder}
        autoFocus={autoFocus}
        data-autofocus={autoFocus || undefined}
        onChange={(event) => onChange(event.target.value)}
      />
    </div>
  );
}

export interface Option {
  value: string;
  label: string;
}

interface SelectProps {
  value: string;
  options: Option[];
  onChange: (value: string) => void;
  label: string;
}

export function Select({ value, options, onChange, label }: SelectProps) {
  return (
    <select className={styles.input} value={value} aria-label={label} onChange={(event) => onChange(event.target.value)}>
      {options.map((option) => (
        <option key={option.value} value={option.value}>
          {option.label}
        </option>
      ))}
    </select>
  );
}

interface SegmentedProps<T extends string> {
  value: T;
  options: { value: T; label: string }[];
  onChange: (value: T) => void;
  label: string;
}

export function Segmented<T extends string>({ value, options, onChange, label }: SegmentedProps<T>) {
  return (
    <div className={styles.segments} role="group" aria-label={label}>
      {options.map((option) => (
        <button
          key={option.value}
          type="button"
          className={styles.segment}
          aria-pressed={option.value === value}
          onClick={() => onChange(option.value)}
        >
          {option.label}
        </button>
      ))}
    </div>
  );
}

export function Field({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className={styles.field}>
      <span className={styles.label}>{label}</span>
      {children}
    </div>
  );
}

/** A setting: description on the left, control on the right. */
export function SettingRow({ label, hint, children }: { label: ReactNode; hint?: ReactNode; children: ReactNode }) {
  return (
    <div className={styles.row}>
      <div>
        <div>{label}</div>
        {hint && <div className={styles.hint}>{hint}</div>}
      </div>
      <div>{children}</div>
    </div>
  );
}

interface CheckboxProps {
  checked: boolean;
  onChange: (checked: boolean) => void;
  children: ReactNode;
}

export function Checkbox({ checked, onChange, children }: CheckboxProps) {
  return (
    <label className={styles.checkbox}>
      <input type="checkbox" checked={checked} onChange={(event) => onChange(event.target.checked)} />
      <span>{children}</span>
    </label>
  );
}

export { styles as fieldStyles };
