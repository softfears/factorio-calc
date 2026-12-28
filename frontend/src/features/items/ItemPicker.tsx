import { useMemo, useState } from 'react';
import { Dialog } from '../../components/Dialog';
import { SearchField } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { Item } from '../../types/gameData';
import { ITEM_GROUP_LABELS } from '../../utils/labels';
import { researchLast } from '../../utils/research';
import styles from './ItemPicker.module.css';

interface ItemPickerProps {
  title: string;
  onPick: (itemId: string) => void;
  onClose: () => void;
  /** Limits the list, e.g. to items that can be produced. */
  filter?: (item: Item) => boolean;
}

export function ItemPicker({ title, onPick, onClose, filter }: ItemPickerProps) {
  const { dataset } = useGameIndex();
  const [search, setSearch] = useState('');
  const [group, setGroup] = useState<string>();

  const available = useMemo(() => researchLast(filter ? dataset.items.filter(filter) : dataset.items), [dataset, filter]);
  const groups = [...new Set(available.map((item) => item.group))];
  const activeGroup = group ?? groups[0];
  const phrase = search.trim().toLowerCase();
  const visible = available.filter((item) =>
    phrase ? item.name.toLowerCase().includes(phrase) : item.group === activeGroup,
  );

  return (
    <Dialog title={title} onClose={onClose} width={860}>
      <div className={styles.toolbar}>
        <SearchField value={search} onChange={setSearch} placeholder="Szukaj po angielskiej nazwie z gry" autoFocus />
        {!phrase && (
          <div className={styles.groups} role="group" aria-label="Kategorie">
            {groups.map((id) => (
              <button
                key={id}
                type="button"
                className={styles.group}
                aria-pressed={id === activeGroup}
                onClick={() => setGroup(id)}
              >
                {ITEM_GROUP_LABELS[id] ?? id}
              </button>
            ))}
          </div>
        )}
      </div>
      <div className={styles.grid}>
        {visible.map((item) => (
          <button
            key={item.id}
            type="button"
            className={styles.item}
            onClick={() => {
              onPick(item.id);
              onClose();
            }}
          >
            <ItemIcon id={item.id} size={28} />
            {item.name}
          </button>
        ))}
        {visible.length === 0 && <p className={styles.none}>Nic nie pasuje do „{search}”.</p>}
      </div>
    </Dialog>
  );
}
