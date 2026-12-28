package com.factorioplanner.production;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Modules that the program puts into machines by itself.
 *
 * @param tier the best modules that the player has; {@code null} means the first ones
 */
public record ModuleStrategy(@NotNull ModuleGoal goal, @Min(1) @Max(3) Integer tier) {

    public ModuleStrategy {
        tier = tier == null ? 1 : tier;
    }
}
