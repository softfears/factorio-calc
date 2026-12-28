package com.factorioplanner.recipe;

import com.factorioplanner.item.IconPosition;
import com.factorioplanner.machine.Effect;

import java.util.List;
import java.util.Set;

/**
 * @param categories          a machine can run the recipe if it supports any of these
 * @param seconds             duration of one craft at crafting speed 1
 * @param maximumProductivity cap of the total productivity bonus; {@code null} means no cap
 * @param surfaces            planets on which the recipe works; empty means everywhere
 * @param machineless         a process without a machine, such as spoiling
 * @param depletingYield      output scales with the yield of the resource field (oil and similar)
 * @param fixedDuration       crafting speed does not shorten it (rocket launch animation)
 * @param powerWatts          overrides the power draw of the machine while this recipe runs
 * @param neighbourBonusFrom  reactor whose neighbours add energy to this recipe, or {@code null}
 * @param research            what the technology takes and gives, for recipes of laboratories; {@code null} for all others and
 *                            for laboratories that only use up packs
 */
public record Recipe(
        String id,
        String name,
        RecipeKind kind,
        List<String> categories,
        double seconds,
        List<Ingredient> ingredients,
        List<Product> products,
        IconPosition icon,
        Set<Effect> allowedEffects,
        Double maximumProductivity,
        List<String> surfaces,
        boolean machineless,
        boolean depletingYield,
        boolean fixedDuration,
        Double powerWatts,
        String neighbourBonusFrom,
        Research research) {

    public Recipe {
        categories = categories == null ? List.of() : List.copyOf(categories);
        ingredients = ingredients == null ? List.of() : List.copyOf(ingredients);
        products = products == null ? List.of() : List.copyOf(products);
        allowedEffects = allowedEffects == null ? Set.of() : Set.copyOf(allowedEffects);
        surfaces = surfaces == null ? List.of() : List.copyOf(surfaces);
    }

    /** Laboratories without a chosen technology: the product counts used packs, so their bonuses do not multiply it. */
    public boolean countsUsedPacks() {
        return kind == RecipeKind.RESEARCH && research == null;
    }

    public boolean produces(String itemId) {
        return products.stream().anyMatch(p -> p.item().equals(itemId));
    }

    public boolean consumes(String itemId) {
        return ingredients.stream().anyMatch(i -> i.item().equals(itemId));
    }
}
