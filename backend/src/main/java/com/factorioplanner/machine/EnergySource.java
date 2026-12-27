package com.factorioplanner.machine;

import java.util.List;

/**
 * @param activeWatts draw while working, before module effects
 * @param drainWatts  constant draw of a connected machine, also when idle; modules do not change it
 */
public record EnergySource(
        EnergyType type,
        double activeWatts,
        double drainWatts,
        List<String> fuelCategories,
        Double effectivity) {

    public EnergySource {
        fuelCategories = fuelCategories == null ? List.of() : List.copyOf(fuelCategories);
        effectivity = effectivity == null ? 1.0 : effectivity;
    }
}
