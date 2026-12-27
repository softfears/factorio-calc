package com.factorioplanner.machine;

import com.factorioplanner.item.IconPosition;

import java.util.Map;

/** @param effects fractional bonuses at normal quality, e.g. {@code speed: 0.5} */
public record Module(String id, String name, String category, int tier, Map<Effect, Double> effects, IconPosition icon) {

    /** The game keeps whole percent of every effect and tenths of a percent of the chance for quality. */
    private static final int STEPS = 100;
    private static final int QUALITY_STEPS = 1000;
    /** Keeps a product such as 0.1 * 1.3 from landing just below its true value. */
    private static final double ROUNDING_GUARD = 1e-6;

    /** Quality strengthens only the effects that help the player, rounded down; penalties stay the same. */
    public double effect(Effect effect, Quality quality) {
        double value = effects.getOrDefault(effect, 0.0);
        boolean beneficial = effect == Effect.CONSUMPTION ? value < 0 : value > 0;
        if (!beneficial || quality.multiplier() == 1) {
            return value;
        }
        int steps = effect == Effect.QUALITY ? QUALITY_STEPS : STEPS;
        return Math.signum(value) * Math.floor(Math.abs(value) * quality.multiplier() * steps + ROUNDING_GUARD) / steps;
    }
}
