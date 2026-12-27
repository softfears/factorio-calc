package com.factorioplanner.production;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ProductionTarget(
        @NotBlank String itemId,
        @Positive @DecimalMax("1000000000") double amount,
        @NotNull RateUnit unit) {

    public double perSecond() {
        return unit.toPerSecond(amount);
    }
}
