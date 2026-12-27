import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { FactoryLayout } from '../../types/layout';
import { drawnBeltIds } from '../../utils/belts';
import { BeltPicker } from './BeltPicker';
import styles from './BeltPicker.module.css';

interface DrawnBeltsProps {
  layout: FactoryLayout;
  isBusy: boolean;
  onChange: (beltId: string) => void;
}

/** Changes the belts of everything drawn at once. */
export function DrawnBelts({ layout, isBusy, onChange }: DrawnBeltsProps) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const used = [...drawnBeltIds(layout, plan, index)];
  if (used.length === 0) return null;
  return (
    <section className={styles.drawn}>
      <h3>Taśmy w całej fabryce</h3>
      <BeltPicker beltId={used.length === 1 ? used[0] : undefined} isBusy={isBusy} onChange={onChange} />
      <p>
        {used.length > 1 && 'Teraz są różne. '}
        Wybór zmienia wszystkie taśmy na schemacie i na nowo liczy, ile ich trzeba.
      </p>
    </section>
  );
}
