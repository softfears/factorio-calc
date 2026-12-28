package com.factorioplanner.item;

/**
 * An item laid on the ground on which the player walks faster.
 *
 * @param tile         name of the ground in the game; differs from the item, for example {@code stone-path} for bricks
 * @param walkingSpeed multiplier compared to plain ground
 */
public record Flooring(String id, String name, String tile, double walkingSpeed, IconPosition icon) {
}
