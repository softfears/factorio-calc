package com.factorioplanner.recipe;

/**
 * @param amount      expected amount per craft, probability included
 * @param probability chance of the product, for display; {@code null} means certain
 * @param catalyst    part of the amount that productivity does not multiply (e.g. 40 U-235 in Kovarex)
 */
public record Product(String item, double amount, Double probability, double catalyst, Double temperature) {

    public double amountWithProductivity(double productivity) {
        return amount + Math.max(0, amount - catalyst) * productivity;
    }
}
