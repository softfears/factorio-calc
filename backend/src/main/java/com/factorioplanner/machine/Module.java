package com.factorioplanner.machine;

import com.factorioplanner.item.IconPosition;

import java.util.Map;

/** @param effects fractional bonuses at normal quality, e.g. {@code speed: 0.5} */
public record Module(String id, String name, String category, int tier, Map<Effect, Double> effects, IconPosition icon) {

    /** Quality strengthens only the effects that help the player; penalties stay the same. */
    public double effect(Effect effect, Quality quality) {
        double value = effects.getOrDefault(effect, 0.0);
        boolean beneficial = effect == Effect.CONSUMPTION ? value < 0 : value > 0;
        return beneficial ? value * quality.multiplier() : value;
    }
}
