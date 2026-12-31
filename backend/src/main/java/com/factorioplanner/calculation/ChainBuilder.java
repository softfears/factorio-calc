package com.factorioplanner.calculation;

import com.factorioplanner.gamedata.GameDataset;
import com.factorioplanner.production.ProductionPlan;
import com.factorioplanner.power.NuclearRecycling;
import com.factorioplanner.production.ProductionTarget;
import com.factorioplanner.production.RecipeSelector;
import com.factorioplanner.recipe.Recipe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Expands targets down to raw resources. Every item is visited once, so recipes that depend on each other
 * cannot cause an endless expansion.
 */
public final class ChainBuilder {

    private final GameDataset dataset;
    private final ProductionPlan plan;
    private final ProcessFactory factory;
    private final RecipeSelector recipes;
    private final Set<String> goals;

    private final Map<String, Process> processes = new LinkedHashMap<>();
    private final Map<String, Integer> depth = new LinkedHashMap<>();
    private final Set<String> raw = new LinkedHashSet<>();
    private final Deque<String> queue = new ArrayDeque<>();

    public ChainBuilder(GameDataset dataset, ProductionPlan plan, ProcessFactory factory) {
        this.dataset = dataset;
        this.plan = plan;
        this.factory = factory;
        this.recipes = new RecipeSelector(dataset, plan);
        this.goals = plan.targets().stream().map(ProductionTarget::itemId).collect(Collectors.toSet());
    }

    /** @param extraImports items that must come from outside to break a cycle */
    public ProductionChain build(Set<String> extraImports) {
        for (ProductionTarget target : plan.targets()) {
            visit(target.itemId(), 0);
        }
        expand(extraImports);
        // The burner produces spent cells whether their uranium is needed or not.
        if (NuclearRecycling.enabled(dataset, plan) && processes.containsKey(NuclearRecycling.BURN)
                && !extraImports.contains(NuclearRecycling.spentItem(dataset))) {
            activate(dataset.recipe(NuclearRecycling.REPROCESS), depth.getOrDefault(NuclearRecycling.spentItem(dataset), 1));
            expand(extraImports);
        }
        while (addConversionRecipe()) {
            expand(extraImports);
        }
        return new ProductionChain(new ArrayList<>(processes.values()), raw, depth);
    }

    private void visit(String item, int level) {
        if (depth.putIfAbsent(item, level) == null) {
            queue.add(item);
        }
    }

    private void expand(Set<String> extraImports) {
        while (!queue.isEmpty()) {
            String item = queue.poll();
            String recipeId = extraImports.contains(item) ? null : recipes.recipeFor(item, goals.contains(item));
            if (recipeId == null) {
                raw.add(item);
            } else {
                activate(dataset.recipe(recipeId), depth.get(item) + 1);
            }
        }
    }

    private void activate(Recipe recipe, int level) {
        if (!processes.containsKey(recipe.id())) {
            Process process = factory.create(recipe);
            processes.put(recipe.id(), process);
            process.consumption().keySet().forEach(input -> visit(input, level));
        }
    }

    /**
     * Adds a recipe that turns a by-product into something the chain needs. Repeating this lets heavy oil be
     * cracked to light oil once light oil itself is needed for cracking to petroleum gas.
     */
    private boolean addConversionRecipe() {
        List<String> candidates = plan.conversionRecipes() != null
                ? plan.conversionRecipes() : dataset.content().defaults().conversionRecipes();
        Set<String> produced = new LinkedHashSet<>();
        processes.values().forEach(p -> produced.addAll(p.production().keySet()));
        for (String id : candidates) {
            Recipe recipe = dataset.recipe(id);
            boolean usesByProduct = recipe.ingredients().stream().anyMatch(i -> produced.contains(i.item()));
            boolean isNeeded = recipe.products().stream().anyMatch(p -> depth.containsKey(p.item()) && !raw.contains(p.item()));
            if (!processes.containsKey(id) && usesByProduct && isNeeded && recipes.worksHere(recipe)) {
                int level = recipe.products().stream().filter(p -> depth.containsKey(p.item()))
                        .mapToInt(p -> depth.get(p.item())).min().orElse(0);
                activate(recipe, level + 1);
                return true;
            }
        }
        return false;
    }
}
