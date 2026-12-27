import { memo } from 'react';
import { MachineIcon, RecipeIcon } from '../../components/GameIcon';
import type { BlueprintContent, DrawnEntity } from '../../types/blueprint';
import styles from './blueprints.module.css';

/** Frame of the dialog around the drawing. */
const MARGINS = 80;
const LARGEST = { width: 440, height: 260 };
const LARGEST_TILE = 22;
/** More icons than this would only be noise. */
const ICONS = 150;

function kindOf({ name, groupId }: DrawnEntity): string | undefined {
  if (groupId) return styles.machine;
  if (/belt|splitter/.test(name)) return styles.belt;
  if (name.includes('inserter')) return styles.inserter;
  if (name.startsWith('pipe') || name === 'pump') return styles.pipe;
  if (name === 'beacon') return styles.beacon;
  return styles.other;
}

/** The blueprint seen from above, tile by tile. */
export const BlueprintDrawing = memo(function BlueprintDrawing({ content, recipes, largest = LARGEST }: {
  content: BlueprintContent;
  recipes: Record<string, string>;
  /** Pixels that the drawing may take. */
  largest?: { width: number; height: number };
}) {
  if (content.drawing.length === 0) return <p className={styles.noDrawing}>Podgląd pominięty, bo rysunek jest za duży.</p>;
  const tile = Math.min(LARGEST_TILE, Math.min(largest.width, window.innerWidth - MARGINS) / content.width, largest.height / content.height);
  const groups = new Map(content.machines.map((group) => [group.id, group]));
  const machines = content.drawing.filter(({ groupId }) => groupId !== undefined);
  return (
    <div className={styles.drawing} style={{ width: content.width * tile, height: content.height * tile }}>
      <svg viewBox={`0 0 ${content.width} ${content.height}`} role="img" aria-label="Podgląd blueprintu">
        {content.drawing.map((entity, at) => (
          <rect
            key={at}
            className={kindOf(entity)}
            x={entity.x + 0.06}
            y={entity.y + 0.06}
            width={entity.width - 0.12}
            height={entity.height - 0.12}
            rx={0.12}
          />
        ))}
      </svg>
      {machines.length <= ICONS &&
        machines.map((entity, at) => {
          const group = entity.groupId ? groups.get(entity.groupId) : undefined;
          if (!group) return null;
          const recipeId = group.recipeId ?? recipes[group.id];
          const size = Math.min(entity.width, entity.height) * tile * 0.72;
          return (
            <span
              key={at}
              className={styles.icon}
              style={{ left: (entity.x + entity.width / 2) * tile, top: (entity.y + entity.height / 2) * tile }}
            >
              {recipeId ? <RecipeIcon id={recipeId} size={size} /> : <MachineIcon id={group.machineId} size={size} />}
            </span>
          );
        })}
    </div>
  );
});
