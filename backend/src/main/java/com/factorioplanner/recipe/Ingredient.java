package com.factorioplanner.recipe;

/**
 * @param minimumTemperature coolest fluid that gives the full effect, or {@code null}
 * @param fluidPort          pipe connection the game reserves for this fluid, from 1; {@code null}: the first free one
 */
public record Ingredient(String item, double amount, Double minimumTemperature, Integer fluidPort) {
}
