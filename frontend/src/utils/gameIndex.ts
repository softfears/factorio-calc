import type {
  Beacon,
  Belt,
  GameDataset,
  GameModule,
  IconPosition,
  Inserter,
  Item,
  Machine,
  Planet,
  PowerSource,
  ProductivityResearch,
  Quality,
  Recipe,
} from '../types/gameData';

import { isLaboratoryWork, laboratoryItem, laboratoryRecipe } from './laboratoryWork';

interface Identified {
  id: string;
}

const byId = <T extends Identified>(list: T[]) => new Map(list.map((entry) => [entry.id, entry]));

/** Entries of the dataset and those that are made on demand. */
class ExtendedMap<T extends Identified> extends Map<string, T> {
  constructor(
    list: T[],
    private readonly create: (id: string) => T | undefined,
  ) {
    super(list.map((entry) => [entry.id, entry]));
  }

  override get(id: string): T | undefined {
    return super.get(id) ?? this.create(id);
  }
}

function groupRecipes(recipes: Recipe[], itemsOf: (recipe: Recipe) => { item: string }[]): Map<string, Recipe[]> {
  const groups = new Map<string, Recipe[]>();
  for (const recipe of recipes) {
    for (const item of new Set(itemsOf(recipe).map((entry) => entry.item))) {
      const group = groups.get(item);
      if (group) group.push(recipe);
      else groups.set(item, [recipe]);
    }
  }
  return groups;
}

/** Many technologies are named after the item that they unlock. */
const researchName = (name: string) => `Badanie: ${name}`;

/** Fast lookups over one dataset. Contains no calculations. */
export class GameIndex {
  readonly dataset: GameDataset;
  readonly items: ReadonlyMap<string, Item>;
  readonly recipes: ReadonlyMap<string, Recipe>;
  readonly machines: ReadonlyMap<string, Machine>;
  readonly modules: ReadonlyMap<string, GameModule>;
  readonly beacons: ReadonlyMap<string, Beacon>;
  readonly belts: ReadonlyMap<string, Belt>;
  readonly inserters: ReadonlyMap<string, Inserter>;
  readonly qualities: ReadonlyMap<string, Quality>;
  readonly research: ReadonlyMap<string, ProductivityResearch>;
  readonly planets: ReadonlyMap<string, Planet>;
  readonly powerSources: ReadonlyMap<string, PowerSource>;
  private readonly producers: ReadonlyMap<string, Recipe[]>;
  private readonly consumers: ReadonlyMap<string, Recipe[]>;

  constructor(dataset: GameDataset) {
    this.dataset = dataset;
    this.items = new ExtendedMap(dataset.items, (id) => laboratoryItem(dataset, id));
    this.recipes = new ExtendedMap(dataset.recipes, (id) => laboratoryRecipe(dataset, id));
    this.machines = byId(dataset.machines);
    this.modules = byId(dataset.modules);
    this.beacons = byId(dataset.beacons);
    this.belts = byId(dataset.belts);
    this.inserters = byId(dataset.inserters);
    this.qualities = byId(dataset.qualities);
    this.research = byId(dataset.productivityResearch);
    this.planets = byId(dataset.planets);
    this.powerSources = byId(dataset.powerSources);
    this.producers = groupRecipes(dataset.recipes, (recipe) => recipe.products);
    this.consumers = groupRecipes(dataset.recipes, (recipe) => recipe.ingredients);
  }

  itemName(id: string): string {
    const item = this.items.get(id);
    return item?.type === 'RESEARCH' && !isLaboratoryWork(id) ? researchName(item.name) : (item?.name ?? id);
  }

  recipeName(id: string): string {
    const recipe = this.recipes.get(id);
    return recipe?.kind === 'RESEARCH' && !isLaboratoryWork(id) ? researchName(recipe.name) : (recipe?.name ?? id);
  }

  machineName(id: string): string {
    return this.machines.get(id)?.name ?? id;
  }

  isFluid(itemId: string): boolean {
    return this.items.get(itemId)?.type === 'FLUID';
  }

  isEnergy(itemId: string): boolean {
    return this.items.get(itemId)?.type === 'ENERGY';
  }

  isResearch(itemId: string): boolean {
    return this.items.get(itemId)?.type === 'RESEARCH';
  }

  /** Whether belts or pipes carry it. */
  isTransported(itemId: string): boolean {
    return !this.isEnergy(itemId) && !this.isResearch(itemId);
  }

  recipesProducing(itemId: string): Recipe[] {
    const laboratories = isLaboratoryWork(itemId) ? this.recipes.get(itemId) : undefined;
    return laboratories ? [laboratories] : (this.producers.get(itemId) ?? []);
  }

  recipesConsuming(itemId: string): Recipe[] {
    return this.consumers.get(itemId) ?? [];
  }

  machinesFor(recipe: Recipe): Machine[] {
    if (recipe.machineless) return [];
    return this.dataset.machines.filter(
      (machine) =>
        machine.categories.some((category) => recipe.categories.includes(category)) &&
        (machine.maximumIngredients === undefined || recipe.ingredients.length <= machine.maximumIngredients),
    );
  }

  /** Icon of a recipe: its own, or the one of its first product. */
  recipeIcon(recipe: Recipe): IconPosition | undefined {
    const product = recipe.products[0]?.item;
    return recipe.icon ?? (product ? this.items.get(product)?.icon : undefined);
  }
}
