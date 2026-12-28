package com.factorioplanner.defence;

import com.factorioplanner.item.IconPosition;

import java.util.List;

/**
 * A building that protects a factory.
 *
 * @param size           tiles from west to east and from north to south, facing north
 * @param range          reach in tiles; for a mine the distance at which it explodes, for a wall {@code null}
 * @param minimumRange   enemies closer than this are safe from it
 * @param ammoId         the simplest ammunition that fits, {@code null} when it needs none
 * @param friendlyFire   its shots go through everything in their way, the player's own walls too
 * @param fluidId        the first fluid that it can fire
 * @param fluidPerSecond used only while it fires
 * @param electric       works only with electricity
 * @param drainWatts     electric power while it waits for enemies
 */
public record Defence(String id, String name, Kind kind, List<Integer> size, Double range, double minimumRange, String ammoId,
                      boolean friendlyFire, String fluidId, double fluidPerSecond, boolean electric, double drainWatts, IconPosition icon) {

    public enum Kind {
        TURRET, MINE, WALL
    }

    public int width() {
        return size.getFirst();
    }

    public int depth() {
        return size.getLast();
    }
}
