package com.factorioplanner.recipe;

/** @param minimumTemperature coolest fluid that gives the full effect, or {@code null} */
public record Ingredient(String item, double amount, Double minimumTemperature) {
}
