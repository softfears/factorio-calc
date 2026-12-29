package com.factorioplanner.construction;

import com.factorioplanner.construction.FactoryBuilder.PoleChoice;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * A power plant to lay out.
 *
 * @param planetId   {@code null} for the first planet of the dataset
 * @param fuelItemId fuel of boilers and heating towers; {@code null} means the usual fuel of the planet
 * @param megawatts  what the plant has to give all the time, without what it uses itself
 * @param beltId     belt that brings fuel; {@code null} for the slowest one
 * @param poles      {@code null} for the kind that suits the plant best
 */
public record PlantOrder(@NotBlank String datasetId, String planetId, @NotBlank String sourceId, String fuelItemId,
                         @NotNull @Positive @DecimalMax("100000") Double megawatts, String beltId, PoleChoice poles) {
}
