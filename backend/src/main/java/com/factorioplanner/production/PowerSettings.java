package com.factorioplanner.production;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * The factory's own power plant.
 *
 * @param fuelItemId      fuel of boilers and heating towers; {@code null} means the usual fuel of the planet
 * @param coverFactory    whether the plant follows the demand of the factory, its own machines included
 * @param extraMegawatts  power on top of that, or all of it for a separate power plant
 * @param groupedReactors whether reactors stand side by side for the neighbour bonus
 * @param kovarexEnrichment legacy explicit enrichment choice; {@code null} uses automatic enrichment where supported
 */
public record PowerSettings(
        @NotBlank String sourceId,
        String fuelItemId,
        Boolean coverFactory,
        @PositiveOrZero @DecimalMax("1000000") Double extraMegawatts,
        Boolean groupedReactors,
        Boolean kovarexEnrichment) {

    public PowerSettings {
        coverFactory = coverFactory == null || coverFactory;
        extraMegawatts = extraMegawatts == null ? 0.0 : extraMegawatts;
        groupedReactors = groupedReactors == null || groupedReactors;
    }

    public PowerSettings(String sourceId, String fuelItemId, Boolean coverFactory, Double extraMegawatts, Boolean groupedReactors) {
        this(sourceId, fuelItemId, coverFactory, extraMegawatts, groupedReactors, null);
    }

    public static PowerSettings of(String sourceId) {
        return new PowerSettings(sourceId, null, null, null, null);
    }

    public boolean asksForPower() {
        return coverFactory || extraMegawatts > 0;
    }

    /** Keeps the choice of recipes and fuel, but asks for no electricity. */
    PowerSettings withoutDemand() {
        return new PowerSettings(sourceId, fuelItemId, false, 0.0, groupedReactors, kovarexEnrichment);
    }
}
