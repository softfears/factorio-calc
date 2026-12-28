import { ArrowRight } from 'lucide-react';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { Product, Recipe } from '../../types/gameData';
import { formatNumber, formatPercent } from '../../utils/format';
import styles from './recipes.module.css';

function Amount({ entry }: { entry: Product }) {
  const index = useGameIndex();
  const chance = entry.probability !== undefined && entry.probability < 1 ? ` (${formatPercent(entry.probability)})` : '';
  return (
    <span className={styles.amount} title={index.itemName(entry.item)}>
      <ItemIcon id={entry.item} size={20} />
      {formatNumber(entry.amount)}
      {chance}
    </span>
  );
}

/** One craft of a recipe: ingredients, products and base time. A technology has no product to show. */
export function RecipeFormula({ recipe }: { recipe: Recipe }) {
  return (
    <span className={styles.formula}>
      {recipe.ingredients.map((ingredient) => (
        <Amount key={ingredient.item} entry={ingredient} />
      ))}
      {recipe.kind !== 'RESEARCH' && (
        <>
          <ArrowRight className={styles.arrow} size={16} aria-label="daje" />
          {recipe.products.map((product, position) => (
            <Amount key={`${product.item}-${position}`} entry={product} />
          ))}
        </>
      )}
      <span className={styles.time}>{formatNumber(recipe.seconds)} s</span>
    </span>
  );
}
