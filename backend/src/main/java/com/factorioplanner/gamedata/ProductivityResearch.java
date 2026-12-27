package com.factorioplanner.gamedata;

import java.util.Map;

/**
 * Endless research that raises productivity.
 *
 * @param recipes        bonus per level, by recipe id
 * @param miningPerLevel bonus per level for every mining recipe
 */
public record ProductivityResearch(String id, String name, Map<String, Double> recipes, double miningPerLevel) {

    public ProductivityResearch {
        recipes = recipes == null ? Map.of() : Map.copyOf(recipes);
    }
}
