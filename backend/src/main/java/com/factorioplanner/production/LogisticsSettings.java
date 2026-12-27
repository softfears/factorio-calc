package com.factorioplanner.production;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** Chosen infrastructure; {@code null} ids mean the slowest belt and the basic inserter of the dataset. */
public record LogisticsSettings(
        String beltId,
        @Min(1) @Max(16) Integer beltStackSize,
        String inserterId,
        @Min(0) @Max(100) Integer inserterCapacityLevel) {

    public static final LogisticsSettings DEFAULT = new LogisticsSettings(null, null, null, null);

    public LogisticsSettings {
        beltStackSize = beltStackSize == null ? 1 : beltStackSize;
        inserterCapacityLevel = inserterCapacityLevel == null ? 0 : inserterCapacityLevel;
    }
}
