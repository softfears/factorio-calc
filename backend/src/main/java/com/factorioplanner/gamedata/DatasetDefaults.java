package com.factorioplanner.gamedata;

import java.util.List;
import java.util.Map;

/**
 * @param recipes           preferred recipe by item id; an item without an entry is a raw resource
 * @param conversionRecipes recipes that turn by-products into needed items (oil cracking)
 * @param machines          preferred machine by recipe category
 * @param fuels             preferred fuel by fuel category
 */
public record DatasetDefaults(
        Map<String, String> recipes,
        List<String> conversionRecipes,
        Map<String, String> machines,
        Map<String, String> fuels) {
}
