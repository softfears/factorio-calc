package com.factorioplanner.production;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * @param stock how many of the item an exported factory keeps in a chest, after which it stops making them; {@code null}
 *              when a belt takes them away without a limit. Does not change any amounts.
 * @param nonstop whether the machines of the item get everything they need to work without a break. The amount is then only the
 *              least one: it grows to what whole machines can make
 */
public record ProductionTarget(
        @NotBlank String itemId,
        @Positive @DecimalMax("1000000000") double amount,
        @NotNull RateUnit unit,
        @Positive @Max(1_000_000) Integer stock,
        Boolean nonstop) {

    public ProductionTarget {
        nonstop = Boolean.TRUE.equals(nonstop) ? true : null;
    }

    public ProductionTarget(String itemId, double amount, RateUnit unit, Integer stock) {
        this(itemId, amount, unit, stock, null);
    }

    public ProductionTarget(String itemId, double amount, RateUnit unit) {
        this(itemId, amount, unit, null);
    }

    public double perSecond() {
        return unit.toPerSecond(amount);
    }

    @JsonIgnore
    public boolean isNonstop() {
        return nonstop != null;
    }
}
