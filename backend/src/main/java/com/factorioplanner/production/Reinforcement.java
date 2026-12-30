package com.factorioplanner.production;

import com.factorioplanner.recipe.Recipe;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.Map;

/**
 * What an exported factory gets beyond its plan, because a trial in the game has shown that it ran short. The plan itself, with
 * its machines and streams, stays as it is. Recipes and items that are not in the factory do nothing.
 *
 * @param machines part of its machines that a recipe gets in addition, by recipe id
 * @param belts    part of a belt's load that is left free in addition, by item id, so that the item gets more belts
 */
public record Reinforcement(@Size(max = 500) Map<String, @NotNull @PositiveOrZero @DecimalMax("3") Double> machines,
                            @Size(max = 500) Map<String, @NotNull @PositiveOrZero @DecimalMax("3") Double> belts) {

    public static final Reinforcement NONE = new Reinforcement(null, null);

    public Reinforcement {
        machines = machines == null ? Map.of() : Map.copyOf(machines);
        belts = belts == null ? Map.of() : Map.copyOf(belts);
    }

    public double ofMachines(Recipe recipe) {
        return machines.getOrDefault(recipe.id(), 0.0);
    }

    public double ofBelts(String itemId) {
        return belts.getOrDefault(itemId, 0.0);
    }
}
