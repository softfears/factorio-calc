import { useState, type ReactNode } from 'react';
import { Dialog } from '../../components/Dialog';
import { Checkbox, SearchField } from '../../components/fields';
import { RecipeIcon } from '../../components/GameIcon';
import type { Recipe } from '../../types/gameData';
import { RECIPE_KIND_LABELS } from '../../utils/labels';
import { RecipeFormula } from './RecipeFormula';
import styles from './recipes.module.css';

const SHOWN_AT_ONCE = 60;

interface RecipePickerProps {
  title: string;
  recipes: Recipe[];
  selectedId?: string;
  onPick: (recipeId: string) => void;
  onClose: () => void;
  /** Choices other than a recipe, shown above the list. */
  extra?: ReactNode;
}

export function RecipePicker({ title, recipes, selectedId, onPick, onClose, extra }: RecipePickerProps) {
  const [search, setSearch] = useState('');
  const recycling = recipes.filter((recipe) => recipe.kind === 'RECYCLING');
  const onlyRecycling = recycling.length === recipes.length;
  const [withRecycling, setWithRecycling] = useState(recycling.some((recipe) => recipe.id === selectedId));

  const phrase = search.trim().toLowerCase();
  const matching = recipes.filter(
    (recipe) =>
      (withRecycling || onlyRecycling || recipe.kind !== 'RECYCLING') && recipe.name.toLowerCase().includes(phrase),
  );

  return (
    <Dialog title={title} onClose={onClose} width={680}>
      {recipes.length > 8 && <SearchField value={search} onChange={setSearch} placeholder="Szukaj receptury" autoFocus />}
      <div className={styles.list}>
        {extra}
        {matching.slice(0, SHOWN_AT_ONCE).map((recipe) => (
          <button
            key={recipe.id}
            type="button"
            className={styles.option}
            aria-pressed={recipe.id === selectedId}
            onClick={() => {
              onPick(recipe.id);
              onClose();
            }}
          >
            <span className={styles.optionHead}>
              <RecipeIcon id={recipe.id} />
              <span className={styles.optionName}>{recipe.name}</span>
              <span className={styles.kind}>{RECIPE_KIND_LABELS[recipe.kind]}</span>
            </span>
            <RecipeFormula recipe={recipe} />
          </button>
        ))}
        {matching.length === 0 && <p className={styles.time}>Żadna receptura nie pasuje.</p>}
        {matching.length > SHOWN_AT_ONCE && (
          <p className={styles.time}>
            Widać {SHOWN_AT_ONCE} z {matching.length} receptur. Wpisz nazwę, aby zawęzić listę.
          </p>
        )}
        {recycling.length > 0 && !onlyRecycling && (
          <Checkbox checked={withRecycling} onChange={setWithRecycling}>
            Pokaż też recykling ({recycling.length})
          </Checkbox>
        )}
      </div>
    </Dialog>
  );
}
