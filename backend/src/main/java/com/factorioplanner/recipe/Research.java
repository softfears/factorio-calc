package com.factorioplanner.recipe;

import java.util.List;

/**
 * A technology that laboratories research.
 *
 * @param units   research units until it is done; for an endless one, until its first level is
 * @param endless whether it has infinitely many levels, each one more expensive
 * @param unlocks science packs that can be made afterwards
 */
public record Research(long units, boolean endless, List<String> unlocks) {

    public Research {
        unlocks = unlocks == null ? List.of() : List.copyOf(unlocks);
    }
}
