package com.factorioplanner.machine;

import com.factorioplanner.item.IconPosition;
import com.factorioplanner.recipe.Recipe;

import java.util.List;
import java.util.Set;

/**
 * @param speed              crafting speed, mining speed, or the number of crops grown in parallel
 * @param baseProductivity   built-in bonus, e.g. 0.5 of a foundry
 * @param maximumIngredients limit of ingredient kinds; {@code null} means no limit
 * @param size               width and height in tiles
 * @param fluidInputs        pipe connections for ingredients, in the order in which recipes fill them
 * @param fluidOutputs       pipe connections for products
 * @param ingredientShare    part of the ingredients that is really used up, e.g. 0.5 of a biolab
 * @param surfaces           planets on which it can stand; empty means everywhere
 */
public record Machine(
        String id,
        String name,
        MachineKind kind,
        double speed,
        List<String> categories,
        EnergySource energy,
        int moduleSlots,
        Set<Effect> allowedEffects,
        boolean acceptsBeacons,
        double baseProductivity,
        Double ingredientShare,
        Integer maximumIngredients,
        List<Integer> size,
        List<FluidPort> fluidInputs,
        List<FluidPort> fluidOutputs,
        List<String> surfaces,
        boolean qualityAffectsSpeed,
        IconPosition icon) {

    public Machine {
        categories = categories == null ? List.of() : List.copyOf(categories);
        allowedEffects = allowedEffects == null ? Set.of() : Set.copyOf(allowedEffects);
        ingredientShare = ingredientShare == null ? 1.0 : ingredientShare;
        size = size == null ? List.of(3, 3) : List.copyOf(size);
        fluidInputs = fluidInputs == null ? List.of() : List.copyOf(fluidInputs);
        fluidOutputs = fluidOutputs == null ? List.of() : List.copyOf(fluidOutputs);
        surfaces = surfaces == null ? List.of() : List.copyOf(surfaces);
    }

    public boolean canRun(Recipe recipe) {
        return !recipe.machineless()
                && recipe.categories().stream().anyMatch(categories::contains)
                && (maximumIngredients == null || recipe.ingredients().size() <= maximumIngredients);
    }

    /** Tiles around the machine from which an inserter can reach it. */
    public int perimeter() {
        return 2 * (size.get(0) + size.get(1));
    }
}
