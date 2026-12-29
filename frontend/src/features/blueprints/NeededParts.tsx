import { Hammer } from 'lucide-react';
import { useMemo } from 'react';
import { Button } from '../../components/Button';
import { NumberField } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useOwnedStore } from '../../stores/ownedStore';
import { useProjectStore } from '../../stores/projectStore';
import type { ExportedBlueprint } from '../../types/blueprint';
import { mostInChest, partGroupsFor, type PartStock } from '../../utils/buildingParts';
import { formatInteger } from '../../utils/format';
import { missingParts, neededParts } from '../../utils/materials';
import styles from './blueprints.module.css';

interface NeededPartsProps {
  exported: ExportedBlueprint;
  /** Opens a factory of what the player lacks. Without it there is no such button. */
  onMakeParts?: (parts: PartStock) => void;
}

/** What it takes to build the factory in an ordinary game, and what of it the player lacks. */
export function NeededParts({ exported, onMakeParts }: NeededPartsProps) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const { owned, setOwned } = useOwnedStore();
  const needed = useMemo(() => neededParts(exported, index), [exported, index]);
  const missing = missingParts(needed, owned);
  const lacking = new Map(missing.map(({ itemId, count }) => [itemId, count]));
  const makeable = new Set(partGroupsFor(plan, index).flatMap(({ itemIds }) => itemIds));
  const toMake = missing.filter(({ itemId }) => makeable.has(itemId));
  const hasBeacons = exported.content.machines.some(({ setup }) => (setup.beacons?.length ?? 0) > 0);
  return (
    <section>
      <h3>Co musisz mieć</h3>
      <p className={styles.hint}>
        Tyle części zużyje {exported.copies > 1 ? `${formatInteger(exported.copies)} razy wklejony blueprint` : 'ten blueprint'}. Wpisz, ile już masz, a zobaczysz, czego brakuje. Puste pole znaczy, że nie masz nic.
        {hasBeacons && ' Moduły do beaconów dolicz osobno.'}
      </p>
      <ul className={styles.needed}>
        {needed.map(({ itemId, count }) => {
          const lack = lacking.get(itemId);
          return (
            <li key={itemId}>
              <ItemIcon id={itemId} size={24} />
              <span>
                {formatInteger(count)}× {index.itemName(itemId)}
                <small>{lack === undefined ? 'masz wszystko' : `brakuje ${formatInteger(lack)}`}</small>
              </span>
              <NumberField
                label={`${index.itemName(itemId)}: ile masz`}
                value={owned[itemId]}
                integer
                placeholder="Ile masz"
                onChange={(value) => setOwned(itemId, value)}
                onClear={() => setOwned(itemId, undefined)}
              />
            </li>
          );
        })}
      </ul>
      {onMakeParts && toMake.length > 0 && (
        <Button icon={Hammer} onClick={() => onMakeParts(new Map(toMake.map(({ itemId, count }) => [itemId, Math.min(count, mostInChest(itemId, index))])))}>
          Zaplanuj fabrykę brakujących części
        </Button>
      )}
    </section>
  );
}
