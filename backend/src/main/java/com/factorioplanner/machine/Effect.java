package com.factorioplanner.machine;

import com.fasterxml.jackson.annotation.JsonValue;

/** Module effects that change production or energy use. */
public enum Effect {
    SPEED, PRODUCTIVITY, CONSUMPTION, QUALITY;

    @JsonValue
    public String id() {
        return name().toLowerCase();
    }
}
