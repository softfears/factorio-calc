import { Truck } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { activeRecipe, chooseRecipe, importItem, powerRecipe } from '../../utils/plan';
import styles from './ItemSupply.module.css';
import { RecipePicker } from './RecipePicker';
import recipeStyles from './recipes.module.css';

/** Where the plan takes an item from: a recipe, or a delivery from outside the factory. */
export function ItemSupply({ itemId }: { itemId: string }) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const [picking, setPicking] = useState(false);

  const recipes = index.recipesProducing(itemId);
  const active = activeRecipe(plan, index, itemId);
  const isFixed = powerRecipe(plan, index, itemId) !== undefined;
  const name = index.itemName(itemId);

  return (
    <div className={styles.supply}>
      <ItemIcon id={itemId} />
      <div className={styles.text}>
        <div>{name}</div>
        <div className={styles.origin} title={isFixed ? 'Wynika z wybranego źródła prądu' : undefined}>
          {active ? index.recipeName(active) : 'Dostawa z zewnątrz'}
        </div>
      </div>
      {recipes.length > 0 && !isFixed && <Button onClick={() => setPicking(true)}>Zmień</Button>}
      {picking && (
        <RecipePicker
          title={`Skąd wziąć: ${name}`}
          recipes={recipes}
          selectedId={active}
          onPick={(recipeId) => updatePlan(chooseRecipe(plan, index, itemId, recipeId))}
          onClose={() => setPicking(false)}
          extra={
            <button
              type="button"
              className={recipeStyles.option}
              aria-pressed={active === undefined}
              onClick={() => {
                updatePlan(importItem(plan, itemId));
                setPicking(false);
              }}
            >
              <span className={recipeStyles.optionHead}>
                <Truck size={24} aria-hidden />
                <span className={recipeStyles.optionName}>Dostawa z zewnątrz</span>
              </span>
              <span className={recipeStyles.time}>Fabryka dostaje gotowy przedmiot, a jego produkcja nie jest rozwijana.</span>
            </button>
          }
        />
      )}
    </div>
  );
}
