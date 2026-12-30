package com.factorioplanner.simulation;

import java.util.HashSet;
import java.util.Set;

/** Pipes that are connected with each other. A fluid is in all of them at once. */
final class PipeNetwork {

    /** What one tile of a pipe holds; a network of any size takes at least one more craft of a large machine. */
    private static final double ROOM_PER_TILE = 100;
    private static final double LEAST_ROOM = 1000;

    final Set<Tile> tiles = new HashSet<>();
    /** {@code null} until a machine, a station or a turret says what is in it. */
    String fluid;
    double amount;
    /** Comes from outside without a limit. */
    boolean isEndless;
    /** Whether everything that gets into it leaves the blueprint. */
    boolean isDrain;

    boolean isFull() {
        return amount >= LEAST_ROOM + ROOM_PER_TILE * tiles.size();
    }

    boolean has(double needed) {
        return isEndless || amount >= needed - 1e-9;
    }

    void take(double used) {
        if (!isEndless) {
            amount -= used;
        }
    }
}
