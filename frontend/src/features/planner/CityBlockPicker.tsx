import { Field, Segmented } from '../../components/fields';
import type { CityBlockSize } from '../../types/plan';
import styles from './planner.module.css';

const AUTOMATIC = 'AUTOMATIC';
const SIZES: Record<CityBlockSize, string> = {
  96: 'Najmniejsze bloki. Maszyn jednego rodzaju często nie zmieści się w jednym, więc takich samych bloków będzie więcej, a pociągi mają krócej.',
  128: 'Średnie bloki. W jednym mieści się zwykle cała produkcja jednej rzeczy dla średniej fabryki.',
  160: 'Największe bloki, dobre do dużej produkcji. W małej fabryce zostanie w nich dużo pustego miejsca.',
};
const OPTIONS = [{ value: AUTOMATIC, label: 'Dobierz sam' }, ...([96, 128, 160] as const).map((size) => ({ value: String(size), label: `${size} × ${size} pól` }))];

const sizeOf = (value: string) => ([96, 128, 160] as const).find((size) => String(size) === value);

interface CityBlockPickerProps {
  size: CityBlockSize | undefined;
  onChange: (size: CityBlockSize | undefined) => void;
}

/** How large the blocks of a city are, counted from the middle of one street to the next. */
export function CityBlockPicker({ size, onChange }: CityBlockPickerProps) {
  return (
    <div className={styles.busSide}>
      <Field label="Jak duże bloki">
        <Segmented label="Jak duże bloki" value={size ? String(size) : AUTOMATIC} options={OPTIONS} onChange={(value) => onChange(sizeOf(value))} />
      </Field>
      <p className={styles.note}>{size ? SIZES[size] : 'Program sprawdzi trzy rozmiary i weźmie ten, przy którym całe miasto zajmie najmniej miejsca.'}</p>
    </div>
  );
}
