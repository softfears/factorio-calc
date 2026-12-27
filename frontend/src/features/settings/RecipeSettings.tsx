import { useState } from 'react';
import { Checkbox, SearchField } from '../../components/fields';
import { Section } from '../../components/Section';
import table from '../../components/table.module.css';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { RecipeFormula } from '../recipes/RecipeFormula';
import { ItemSupply } from '../recipes/ItemSupply';
import styles from './settings.module.css';

/** Default recipes of items that can be made in more than one way, and recipes that process by-products. */
export function RecipeSettings() {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const [search, setSearch] = useState('');
  const { dataset } = index;
  const phrase = search.trim().toLowerCase();
  const isChanged = (id: string) => id in plan.recipeChoices || plan.importedItems.includes(id);
  const items = dataset.items
    .filter(
      (item) =>
        isChanged(item.id) ||
        index.recipesProducing(item.id).filter((recipe) => recipe.kind !== 'RECYCLING').length > 1,
    )
    .filter((item) => item.name.toLowerCase().includes(phrase))
    .sort((a, b) => Number(isChanged(b.id)) - Number(isChanged(a.id)));
  const conversions = plan.conversionRecipes ?? dataset.defaults.conversionRecipes;

  return (
    <>
      <Section title="Domyślne receptury">
        <SearchField value={search} onChange={setSearch} placeholder="Szukaj przedmiotu z kilkoma recepturami" />
        <div className={styles.supplies}>
          {items.map((item) => (
            <ItemSupply key={item.id} itemId={item.id} />
          ))}
          {items.length === 0 && <p className={table.muted}>Nic nie pasuje do „{search}”.</p>}
        </div>
      </Section>
      {dataset.defaults.conversionRecipes.length > 0 && (
        <Section title="Przerób produktów ubocznych">
          <p className={table.muted}>Fabryka użyje tych receptur, gdy powstanie więcej ciężkiego lub lekkiego oleju, niż potrzeba.</p>
          <div className={styles.conversions}>
            {dataset.defaults.conversionRecipes.map((id) => {
              const recipe = index.recipes.get(id);
              return (
                <Checkbox
                  key={id}
                  checked={conversions.includes(id)}
                  onChange={(checked) =>
                    updatePlan({
                      conversionRecipes: checked ? [...conversions, id] : conversions.filter((other) => other !== id),
                    })
                  }
                >
                  {index.recipeName(id)}
                  {recipe && <RecipeFormula recipe={recipe} />}
                </Checkbox>
              );
            })}
          </div>
        </Section>
      )}
    </>
  );
}
