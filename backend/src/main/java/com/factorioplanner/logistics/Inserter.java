package com.factorioplanner.logistics;

import com.factorioplanner.item.IconPosition;

/**
 * @param cycleTicks     ticks of a full turn there and back (60 ticks are one second)
 * @param bulk           uses the bulk capacity research instead of the regular one
 * @param reach          distance in tiles from which it picks up, and to which it puts down
 * @param stackSizeBonus built-in addition to the hand size
 */
public record Inserter(
        String id, String name, int cycleTicks, boolean bulk, int reach, int stackSizeBonus, boolean beltStacking, IconPosition icon) {
}
