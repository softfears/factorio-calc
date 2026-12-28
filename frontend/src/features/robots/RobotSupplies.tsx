import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { RobotService } from '../../types/blueprint';
import { formatInteger, formatPercent, formatPower, plural } from '../../utils/format';
import styles from '../blueprints/blueprints.module.css';

const CONSTRUCTION_ROBOT = 'construction-robot';
const LOGISTIC_ROBOT = 'logistic-robot';
/** Rounded, so that a few tiles at a corner do not count as a gap. */
const WHOLE = 0.995;

function reach(construction: number, logistic: number): string {
  const part = (share: number) => (share >= WHOLE ? 'całej fabryki' : `${formatPercent(share)} fabryki`);
  if (construction >= WHOLE && logistic >= WHOLE) return 'Budowa, naprawa i transport sięgają całej fabryki.';
  return `Budowa i naprawa sięgają ${part(construction)}, a transport ${part(logistic)}.`;
}

/** What the player puts into the roboports and chests so that the robots can start. */
export function RobotSupplies({ robots, deliversAmmo }: { robots: RobotService; deliversAmmo: boolean }) {
  const index = useGameIndex();
  const { roboport, qualities } = index.dataset;
  const { roboports, constructionRobots, logisticRobots, spareParts, store, constructionShare, logisticShare } = robots;
  if (!roboport) return null;
  const count = roboports.length;
  // Before 2.0 robots did not spread by themselves.
  const spreads = !index.dataset.gameVersion.startsWith('1.');
  const robotKinds = [
    { itemId: CONSTRUCTION_ROBOT, amount: constructionRobots, use: 'naprawiają i budują' },
    { itemId: LOGISTIC_ROBOT, amount: logisticRobots, use: 'noszą przedmioty' },
  ].filter(({ amount }) => amount > 0);
  return (
    <section>
      <h3>Sieć logistyczna</h3>
      <p>
        {formatInteger(count)} {plural(count, 'roboport', 'roboporty', 'roboportów')} w jednej sieci. {reach(constructionShare, logisticShare)} Same roboporty biorą {formatPower(count * roboport.idleWatts)}, a gdy ładują
        roboty, więcej: jeden najwyżej {formatPower(roboport.maximumWatts)}.
      </p>
      <h4>1. Włóż do roboportów</h4>
      <ul className={styles.supplies}>
        {robotKinds.map(({ itemId, amount, use }) => (
          <li key={itemId}>
            <ItemIcon id={itemId} size={24} />
            <span>
              {formatInteger(amount)}× {index.itemName(itemId)}
              <small>{use}</small>
            </span>
          </li>
        ))}
      </ul>
      <p className={styles.hint}>
        {spreads
          ? `Możesz włożyć je do ${constructionRobots + logisticRobots <= roboport.robotCapacity ? 'jednego roboportu, zmieści' : 'kilku roboportów, każdy zmieści'} ${formatInteger(roboport.robotCapacity)}. Każdy zamawia swoją część, więc roboty rozlecą się same.`
          : 'Włóż po równo do każdego roboportu.'}
      </p>
      <h4>2. Włóż do skrzyń „Magazyn części”</h4>
      <ul className={styles.supplies}>
        {spareParts.map(({ itemId, qualityId, count: amount }) => (
          <li key={`${itemId} ${qualityId ?? ''}`}>
            <ItemIcon id={itemId} size={24} />
            <span>
              {formatInteger(amount)}× {index.itemName(itemId)}
              {qualityId && <small>{qualities.find(({ id }) => id === qualityId)?.name ?? qualityId}</small>}
            </span>
          </li>
        ))}
      </ul>
      <p className={styles.hint}>
        To zapas na zniszczenia: około 2% każdego budynku i zestawy naprawcze (repair pack).{deliversAmmo && ' Amunicja wystarczy na napełnienie wieżyczek i skrzyń przy nich.'} Roboty biorą z niego same, ale go nie dorabiają, więc uzupełniaj go
        od czasu do czasu. {formatInteger(store.length)} {plural(store.length, 'skrzynia stoi', 'skrzynie stoją', 'skrzyń stoi')} obok siebie, na podglądzie {plural(store.length, 'jest zaznaczona', 'są zaznaczone', 'są zaznaczone')} na żółto.
      </p>
    </section>
  );
}
