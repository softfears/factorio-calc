import { useState, type ReactNode } from 'react';
import { Dialog } from '../../components/Dialog';
import { Checkbox, SearchField } from '../../components/fields';
import { RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { Recipe } from '../../types/gameData';
import { recipeWorks } from '../../utils/plan';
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
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  const [search, setSearch] = useState('');
  const recycling = recipes.filter((recipe) => recipe.kind === 'RECYCLING');
  const onlyRecycling = recycling.length === recipes.length;
  const [withRecycling, setWithRecycling] = useState(recycling.some((recipe) => recipe.id === selectedId));

  const phrase = search.trim().toLowerCase();
  const elsewhere = new Set(recipes.filter((recipe) => !recipeWorks(plan, index, recipe)));
  const matching = recipes
    .filter(
      (recipe) =>
        (withRecycling || onlyRecycling || recipe.kind !== 'RECYCLING') && recipe.name.toLowerCase().includes(phrase),
    )
    .sort((a, b) => Number(elsewhere.has(a)) - Number(elsewhere.has(b)));

  return (
    <Dialog title={title} onClose={onClose} width={680}>
      {recipes.length > 8 && <SearchField value={search} onChange={setSearch} placeholder={recipes.every(({ kind }) => kind === 'RESEARCH') ? 'Szukaj technologii po angielskiej nazwie' : 'Szukaj receptury'} autoFocus />}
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
            {elsewhere.has(recipe) && <span className={styles.time}>Nie działa na tej planecie.</span>}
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
