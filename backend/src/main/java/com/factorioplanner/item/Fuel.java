package com.factorioplanner.item;

import java.util.List;

/** Burning properties of an item; {@code burntResult} is what remains, e.g. a depleted fuel cell. */
public record Fuel(List<String> categories, double energyJoules, String burntResult) {
}
