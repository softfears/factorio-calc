package com.factorioplanner.common;

/** @param path place in the request, e.g. {@code recipeSetups[iron-plate].machineId} */
public record Violation(String path, String message) {
}
