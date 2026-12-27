package com.factorioplanner.common;

/** Turns a theoretical need for machines, belts or inserters into a number to build. */
public final class WholeUnits {

    /** Absorbs floating point noise, so that an exact need of 2 is not rounded to 3. */
    private static final double TOLERANCE = 1e-7;

    private WholeUnits() {
    }

    public static int toBuild(double required) {
        return required <= 0 ? 0 : (int) Math.max(1, Math.ceil(required - TOLERANCE * Math.max(1, required)));
    }
}
