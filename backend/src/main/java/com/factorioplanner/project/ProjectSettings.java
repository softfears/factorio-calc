package com.factorioplanner.project;

import com.factorioplanner.production.RateUnit;

import java.util.UUID;

/**
 * Display preferences of a project and where its factory comes from.
 *
 * @param base factory of an uploaded world that the project extends; {@code null} when it stands on its own
 */
public record ProjectSettings(RateUnit rateUnit, BaseReference base) {

    public static final ProjectSettings DEFAULT = new ProjectSettings(RateUnit.PER_MINUTE, null);

    /** The world may be deleted in the meantime. */
    public record BaseReference(UUID worldId, int surface) {
    }

    public ProjectSettings {
        rateUnit = rateUnit == null ? RateUnit.PER_MINUTE : rateUnit;
    }
}
