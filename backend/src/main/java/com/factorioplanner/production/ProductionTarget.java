package com.factorioplanner.production;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * @param stock how many of the item an exported factory keeps in a chest, after which it stops making them; {@code null}
 *              when a belt takes them away without a limit. Does not change any amounts.
 */
public record ProductionTarget(
        @NotBlank String itemId,
        @Positive @DecimalMax("1000000000") double amount,
        @NotNull RateUnit unit,
        @Positive @Max(1_000_000) Integer stock) {

    public ProductionTarget(String itemId, double amount, RateUnit unit) {
        this(itemId, amount, unit, null);
    }

    public double perSecond() {
        return unit.toPerSecond(amount);
    }
}
