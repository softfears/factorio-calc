package com.factorioplanner.calculation;

import java.util.List;

/**
 * Recipes that depend on each other.
 *
 * @param sustainable the loop makes at least what it consumes and only needs a starting amount
 * @param importedItem the item that has to be supplied from outside when the loop is not sustainable
 */
public record Cycle(List<String> recipeIds, List<String> itemIds, boolean sustainable, String importedItem) {
}
