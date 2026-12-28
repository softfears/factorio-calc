package com.factorioplanner.gamedata;

import java.util.List;

/**
 * Technologies that make laboratories faster.
 *
 * @param speedByLevel whole bonus after each level, the first one first
 */
public record LabResearch(String id, String name, List<Double> speedByLevel) {

    public LabResearch {
        speedByLevel = speedByLevel == null ? List.of() : List.copyOf(speedByLevel);
    }

    public double speedBonus(int level) {
        return level <= 0 || speedByLevel.isEmpty() ? 0 : speedByLevel.get(Math.min(level, speedByLevel.size()) - 1);
    }
}
