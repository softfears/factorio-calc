import { useGameIndex } from '../hooks/useGameData';
import { datasetApi } from '../services/api';
import type { IconPosition } from '../types/gameData';
import { cx } from '../utils/classNames';
import styles from './GameIcon.module.css';

const SPRITE_SIZE = 64;

interface GameIconProps {
  icon?: IconPosition;
  name: string;
  size?: number;
}

/** Icon from the dataset's sprite sheet. Entries without one, e.g. from mods, get their first letter. */
export function GameIcon({ icon, name, size = 24 }: GameIconProps) {
  const { dataset } = useGameIndex();
  if (!icon) {
    return (
      <span className={cx(styles.icon, styles.letter)} style={{ width: size, height: size, fontSize: size / 2 }} title={name}>
        {name.charAt(0)}
      </span>
    );
  }
  return (
    <span className={styles.icon} style={{ width: size, height: size }} title={name} aria-hidden>
      <span
        className={styles.sprite}
        style={{
          backgroundImage: `url(${datasetApi.iconsUrl(dataset.id)})`,
          backgroundPosition: `-${icon.x}px -${icon.y}px`,
          transform: `scale(${size / SPRITE_SIZE})`,
        }}
      />
    </span>
  );
}

export function ItemIcon({ id, size }: { id: string; size?: number }) {
  const index = useGameIndex();
  return <GameIcon icon={index.items.get(id)?.icon} name={index.itemName(id)} size={size} />;
}

export function MachineIcon({ id, size }: { id: string; size?: number }) {
  const index = useGameIndex();
  return <GameIcon icon={index.machines.get(id)?.icon} name={index.machineName(id)} size={size} />;
}

export function RecipeIcon({ id, size }: { id: string; size?: number }) {
  const index = useGameIndex();
  const recipe = index.recipes.get(id);
  return <GameIcon icon={recipe && index.recipeIcon(recipe)} name={index.recipeName(id)} size={size} />;
}
