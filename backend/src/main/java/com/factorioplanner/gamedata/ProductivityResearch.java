package com.factorioplanner.gamedata;

import java.util.Map;

/**
 * Endless research that raises productivity.
 *
 * @param recipes          bonus per level, by recipe id
 * @param miningPerLevel   bonus per level for every mining recipe
 * @param researchPerLevel bonus per level for every technology in a laboratory
 */
public record ProductivityResearch(String id, String name, Map<String, Double> recipes, double miningPerLevel, double researchPerLevel) {

    public ProductivityResearch {
        recipes = recipes == null ? Map.of() : Map.copyOf(recipes);
    }
}
