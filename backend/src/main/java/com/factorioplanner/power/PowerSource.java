package com.factorioplanner.power;

import java.util.Map;

/**
 * A way of making electricity.
 *
 * @param recipes      recipe by item id for everything from electricity down to the fuel or resource
 * @param fuelCategory fuels the user can choose from; {@code null} when there is nothing to choose
 * @param reactor      machine that gains from standing next to others of its kind, or {@code null}
 */
public record PowerSource(
        String id, String name, String description, Map<String, String> recipes, String fuelCategory, String reactor) {

    /** One unit is 1 MJ, so a rate per second reads as MW. */
    public static final String ELECTRICITY = "electricity";
    public static final double WATTS_PER_UNIT = 1e6;

    public PowerSource {
        recipes = recipes == null ? Map.of() : Map.copyOf(recipes);
    }
}
