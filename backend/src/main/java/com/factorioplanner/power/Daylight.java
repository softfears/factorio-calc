package com.factorioplanner.power;

import com.factorioplanner.common.WholeUnits;
import com.factorioplanner.planet.Planet;
import com.factorioplanner.recipe.RecipeKind;

/**
 * Sources that depend on the time of day. Half of a day has full light, dusk and dawn take 20 % each and the night
 * 10 % (<a href="https://wiki.factorio.com/Power_production/Optimal_ratios">wiki: optimal ratios</a>).
 */
public final class Daylight {

    private static final double AVERAGE = 0.7;
    /** Energy that has to wait in accumulators, as a share of a day at peak power. The same for sun and storms. */
    private static final double STORED = 0.168;

    private Daylight() {
    }

    /** Average output of a solar panel on this planet compared with its nominal power. */
    public static double solarShare(Planet planet) {
        return planet.solarPercent() / 100 * (isEndless(planet) ? 1 : AVERAGE);
    }

    /** Accumulators that spread the output of these machines evenly over the whole day. */
    public static int accumulators(RecipeKind kind, Planet planet, double averageWatts, Accumulator accumulator) {
        if (accumulator == null || isEndless(planet) || kind != RecipeKind.SOLAR && kind != RecipeKind.LIGHTNING) {
            return 0;
        }
        // Storms follow the dark part of the day, so their average is the remaining 30 % of the peak.
        double peakWatts = averageWatts / (kind == RecipeKind.SOLAR ? AVERAGE : 1 - AVERAGE);
        double forEnergy = peakWatts * planet.daySeconds() * STORED / accumulator.capacityJoules();
        double forDischarge = averageWatts / accumulator.maximumWatts();
        return WholeUnits.toBuild(Math.max(forEnergy, forDischarge));
    }

    private static boolean isEndless(Planet planet) {
        return planet.daySeconds() <= 0;
    }
}
