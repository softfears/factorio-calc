package com.factorioplanner.project;

import com.factorioplanner.production.RateUnit;

/** Display preferences of a project. */
public record ProjectSettings(RateUnit rateUnit) {

    public static final ProjectSettings DEFAULT = new ProjectSettings(RateUnit.PER_MINUTE);

    public ProjectSettings {
        rateUnit = rateUnit == null ? RateUnit.PER_MINUTE : rateUnit;
    }
}
