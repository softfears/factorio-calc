package com.factorioplanner.machine;

import com.factorioplanner.item.IconPosition;

import java.util.List;
import java.util.Set;

/**
 * @param profile strength of every beacon when N beacons reach a machine (index N-1); empty means no
 *                diminishing returns, as before Factorio 2.0
 */
public record Beacon(
        String id,
        String name,
        int moduleSlots,
        double effectivity,
        double effectivityPerQualityLevel,
        double powerWatts,
        Set<Effect> allowedEffects,
        List<Double> profile,
        IconPosition icon) {

    public Beacon {
        allowedEffects = Set.copyOf(allowedEffects);
        profile = profile == null ? List.of() : List.copyOf(profile);
    }

    /** How strongly the modules of one beacon act when {@code count} beacons reach the machine. */
    public double transmission(int count, Quality quality) {
        double strength = effectivity + effectivityPerQualityLevel * quality.level();
        if (profile.isEmpty() || count < 1) {
            return strength;
        }
        return strength * profile.get(Math.min(count, profile.size()) - 1);
    }
}
