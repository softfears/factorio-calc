package com.factorioplanner.construction;

import java.util.List;

/**
 * A power plant laid out on the game's grid.
 *
 * @param factory     its buildings; the plant may consist of several copies of them
 * @param watts       what all copies together give all the time, without their own use
 * @param ownWatts    what they use themselves
 * @param supplies    what the player has to bring, for all copies together
 * @param startsAlone whether it starts by itself in a network without any other power
 */
public record DesignedPlant(ConstructedFactory factory, double watts, double ownWatts, List<Supply> supplies, boolean startsAlone) {

    /** @param perSecond units per second at full power */
    public record Supply(String itemId, double perSecond) {
    }
}
