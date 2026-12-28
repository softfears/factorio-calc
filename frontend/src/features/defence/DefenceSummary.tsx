import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { AmmoSupply, BuiltDefence } from '../../types/blueprint';
import { formatInteger, formatPower, plural } from '../../utils/format';
import styles from './DefencePicker.module.css';

function ammoText({ chests, onBelt, order }: AmmoSupply) {
  const boxes = `${formatInteger(chests)} ${plural(chests, 'skrzyni', 'skrzyń', 'skrzyń')}`;
  if (order > 0) {
    return `roboty rozwożą ją do ${boxes} przy wieżyczkach i trzymają w każdej po ${formatInteger(order)} sztuk. Ile włożyć na początek, podaje niżej lista „Magazyn części”.`;
  }
  return onBelt > 0
    ? `włóż do ${boxes} przy początku taśmy, ${plural(chests, 'oznaczonej', 'oznaczonych', 'oznaczonych')} tabliczką. Cała taśma mieści ${formatInteger(onBelt)} sztuk. Dalsze wieżyczki czekają, aż się zapełni.`
    : `włóż do ${boxes}, każda wieżyczka ma obok swoją. Taśmą tego nie rozwożę, bo zapełnienie jej byłoby bardzo drogie.`;
}

/** What the defence is made of and what the player has to bring to it. */
export function DefenceSummary({ defence }: { defence: BuiltDefence }) {
  const index = useGameIndex();
  return (
    <section>
      <h3>Obrona</h3>
      <ul className={styles.items}>
        {Object.entries(defence.items).map(([id, count]) => (
          <li key={id} title={index.itemName(id)}>
            <ItemIcon id={id} size={24} />
            {formatInteger(count)}× {index.itemName(id)}
          </li>
        ))}
      </ul>
      {defence.ammo.map((supply) => (
        <p key={supply.itemId}>
          <strong>{index.itemName(supply.itemId)}</strong>{supply.order > 0 ? '' : ' (albo lepsza amunicja tego rodzaju)'}: {ammoText(supply)}
        </p>
      ))}
      {defence.idleWatts > 0 && <p>Gdy nikt nie atakuje, obrona pobiera {formatPower(defence.idleWatts)}. W czasie walki dużo więcej. Moc fabryki w planie tego nie obejmuje.</p>}
    </section>
  );
}
