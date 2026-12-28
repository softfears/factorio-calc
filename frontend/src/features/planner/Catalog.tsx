import { ArrowDownToLine, Rows3, Truck, WandSparkles, type LucideIcon } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Checkbox, NumberField, SearchField } from '../../components/fields';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { Recipe } from '../../types/gameData';
import type { LayoutNode } from '../../types/layout';
import { cx } from '../../utils/classNames';
import { fromUnit, unitLabel } from '../../utils/format';
import { ITEM_GROUP_LABELS, RECIPE_KIND_LABELS } from '../../utils/labels';
import { researchLast } from '../../utils/research';
import { RecipeFormula } from '../recipes/RecipeFormula';
import styles from './tools.module.css';

export type CatalogChoice = Pick<LayoutNode, 'type' | 'recipeId' | 'itemId' | 'machineCount' | 'ratePerSecond'>;

interface CatalogProps {
  onAdd: (choice: CatalogChoice) => void;
  /** Adds a target together with the whole production behind it. */
  onAddChain: (itemId: string, ratePerSecond: number) => void;
  onClose: () => void;
  /** Switch to the other ways of adding something. */
  tabs: ReactNode;
}

const SHOWN_AT_ONCE = 40;

const ENDS: { type: 'SOURCE' | 'SINK' | 'BUS'; icon: LucideIcon; name: string }[] = [
  { type: 'SOURCE', icon: Truck, name: 'Dostawa z zewnątrz' },
  { type: 'SINK', icon: ArrowDownToLine, name: 'Odbiór z fabryki' },
  { type: 'BUS', icon: Rows3, name: 'Linia main busa' },
];

function RecipeList({ title, recipes, onPick }: { title: string; recipes: Recipe[]; onPick: (recipe: Recipe) => void }) {
  if (recipes.length === 0) return null;
  return (
    <section className={styles.recipes}>
      <h3>{title}</h3>
      {recipes.slice(0, SHOWN_AT_ONCE).map((recipe) => (
        <button key={recipe.id} type="button" className={styles.recipe} onClick={() => onPick(recipe)}>
          <RecipeIcon id={recipe.id} size={28} />
          <span className={styles.recipeName}>{recipe.name}</span>
          <span className={styles.muted}>{RECIPE_KIND_LABELS[recipe.kind]}</span>
          <span className={styles.recipeFormula}>
            <RecipeFormula recipe={recipe} />
          </span>
        </button>
      ))}
      {recipes.length > SHOWN_AT_ONCE && (
        <p className={styles.muted}>
          Widać {SHOWN_AT_ONCE} z {recipes.length} receptur. Pozostałe znajdziesz, wybierając produkt, który ma powstać.
        </p>
      )}
    </section>
  );
}

function ItemDetails({ itemId, onAdd, onAddChain }: { itemId: string } & Omit<CatalogProps, 'onClose' | 'tabs'>) {
  const index = useGameIndex();
  const unit = useUnitOf()(itemId);
  const [amount, setAmount] = useState<number>();
  const [withRecycling, setWithRecycling] = useState(false);
  const wanted = (recipe: Recipe) => withRecycling || recipe.kind !== 'RECYCLING';
  const making = index.recipesProducing(itemId);
  const using = index.recipesConsuming(itemId);
  const recycling = [...making, ...using].filter(({ kind }) => kind === 'RECYCLING').length;
  const addMachines = (recipe: Recipe) =>
    onAdd({ type: 'MACHINES', recipeId: recipe.id, machineCount: recipe.machineless ? undefined : 1 });
  return (
    <div className={styles.details}>
      <header className={styles.itemHead}>
        <ItemIcon id={itemId} size={40} />
        <h3>{index.itemName(itemId)}</h3>
      </header>
      {making.length > 0 && (
        <div className={styles.chain}>
          <NumberField
            label={`Ile ma powstawać ${unitLabel(unit)}`}
            value={amount}
            min={0.0001}
            max={1e6}
            placeholder="Ile?"
            onChange={setAmount}
            onClear={() => setAmount(undefined)}
          />
          <span>{unitLabel(unit)}</span>
          <Button
            variant="primary"
            icon={WandSparkles}
            disabled={amount === undefined}
            title={amount === undefined ? 'Najpierw wpisz, ile ma powstawać' : undefined}
            onClick={() => amount !== undefined && onAddChain(itemId, fromUnit(amount, unit))}
          >
            Dodaj cały łańcuch
          </Button>
        </div>
      )}
      <div className={styles.ends}>
        {ENDS.map(({ type, icon, name }) => (
          <Button key={type} icon={icon} onClick={() => onAdd({ type, itemId })}>
            {name}
          </Button>
        ))}
      </div>
      <RecipeList title="Jak powstaje" recipes={making.filter(wanted)} onPick={addMachines} />
      <RecipeList title="Do czego służy" recipes={using.filter(wanted)} onPick={addMachines} />
      {recycling > 0 && (
        <Checkbox checked={withRecycling} onChange={setWithRecycling}>
          Pokaż też recykling ({recycling})
        </Checkbox>
      )}
    </div>
  );
}

/** Everything that can be put on the canvas, found by the item: how it is made, what it is for and where it enters or leaves. */
export function Catalog({ onAdd, onAddChain, onClose, tabs }: CatalogProps) {
  const { dataset } = useGameIndex();
  const [search, setSearch] = useState('');
  const [itemId, setItemId] = useState<string>();
  const phrase = search.trim().toLowerCase();
  const visible = researchLast(dataset.items).filter((item) => item.name.toLowerCase().includes(phrase));
  const groups = [...new Set(visible.map((item) => item.group))].sort(
    (a, b) => Number(b === 'intermediate-products') - Number(a === 'intermediate-products'),
  );
  const chosen = itemId !== undefined && visible.some(({ id }) => id === itemId) ? itemId : phrase ? visible[0]?.id : undefined;
  return (
    <Dialog title="Co dodać do fabryki?" onClose={onClose} width={1040}>
      {tabs}
      <div className={styles.catalog}>
        <div className={styles.items}>
          <SearchField value={search} onChange={setSearch} placeholder="Szukaj po angielskiej nazwie z gry" autoFocus />
          <div className={styles.itemList}>
            {groups.map((group) => (
              <section key={group}>
                <h3>{ITEM_GROUP_LABELS[group] ?? group}</h3>
                <div className={styles.tiles}>
                  {visible
                    .filter((item) => item.group === group)
                    .map((item) => (
                      <button
                        key={item.id}
                        type="button"
                        className={cx(styles.tile, phrase !== '' && styles.namedTile)}
                        aria-pressed={item.id === chosen}
                        aria-label={item.name}
                        title={item.name}
                        onClick={() => setItemId(item.id)}
                      >
                        <ItemIcon id={item.id} size={32} />
                        {phrase !== '' && item.name}
                      </button>
                    ))}
                </div>
              </section>
            ))}
            {visible.length === 0 && <p className={styles.muted}>Nic nie pasuje do „{search}”.</p>}
          </div>
        </div>
        {chosen ? (
          <ItemDetails key={chosen} itemId={chosen} onAdd={onAdd} onAddChain={onAddChain} />
        ) : (
          <p className={cx(styles.details, styles.muted)}>Wybierz przedmiot, a zobaczysz receptury, które go wytwarzają i zużywają.</p>
        )}
      </div>
    </Dialog>
  );
}
