import { Check, Copy } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { cx } from '../../utils/classNames';
import { formatInteger } from '../../utils/format';
import { LayoutDrawing } from './LayoutDrawing';
import styles from './guide.module.css';
import { blueprintText } from './layouts/guideBlueprint';
import { buildingsOf, partsOf, sizeOf, type GuideLayout } from './layouts/guideLayout';

/** Wider drawings stand above their text. */
const WIDEST_BESIDE_TEXT = 12;

function CopyButton({ layout }: { layout: GuideLayout }) {
  const { dataset } = useGameIndex();
  const [copied, setCopied] = useState<'done' | 'failed'>();
  const copy = async () => {
    try {
      await navigator.clipboard.writeText(await blueprintText(layout, dataset.gameVersion));
      setCopied('done');
    } catch {
      setCopied('failed');
    }
  };
  return (
    <div className={styles.copy}>
      <Button icon={copied === 'done' ? Check : Copy} onClick={() => void copy()}>
        {copied === 'done' ? 'Skopiowano' : 'Kopiuj do gry'}
      </Button>
      <span role="status">
        {copied === 'done' && 'W grze kliknij na pasku skrótów „Zaimportuj kod” (Import string), wklej i zatwierdź.'}
        {copied === 'failed' && 'Przeglądarka nie pozwoliła skopiować. Kliknij stronę i spróbuj jeszcze raz.'}
      </span>
    </div>
  );
}

/** A drawing with its explanation, the list of buildings and the text for the game. */
export function LayoutBlock({ layout, text, notes }: { layout: GuideLayout; text: string; notes?: string[] }) {
  const index = useGameIndex();
  const buildings = buildingsOf(layout);
  const isBeside = sizeOf(buildings).width <= WIDEST_BESIDE_TEXT;
  return (
    <div className={cx(styles.layout, isBeside && styles.beside)}>
      <LayoutDrawing layout={layout} />
      <div className={styles.layoutText}>
        <p>{text}</p>
        {notes && (
          <ul className={styles.practices}>
            {notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        )}
        <ul className={styles.parts} aria-label="Potrzebne budynki">
          {partsOf(buildings).map(([id, count]) => (
            <li key={id}>
              <ItemIcon id={id} size={20} />
              {formatInteger(count)}× {index.itemName(id)}
            </li>
          ))}
        </ul>
        <CopyButton layout={layout} />
      </div>
    </div>
  );
}
