package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.TrainOrder;
import com.factorioplanner.logistics.Belt;
import com.factorioplanner.logistics.Inserter;

/**
 * One station of a city block. It handles a single item.
 *
 * @param perSecond  planned stream
 * @param lot        what one train brings
 * @param chests     beside each wagon; 0 for a fluid, which has tanks
 * @param slots      places of a chest that may be filled
 * @param wagonArm   inserter between a chest and the train
 * @param beltArm    inserter between a chest and the belt
 * @param belt       {@code null} for a fluid
 * @param order      what the trains that belong here do; {@code null} where they only come by
 * @param trains     how many belong here
 * @param room       at a station that unloads: trains are ordered while a whole load is missing to this many items
 * @param urgency    priority of a station that unloads while it is empty
 */
record CityStop(Kind kind, String itemId, String station, double perSecond, int lot, int chests, int slots, Inserter wagonArm, Inserter beltArm, Belt belt,
                TrainOrder order, int trains, int room, int urgency) {

    enum Kind {
        /** Takes the item from the block to the trains. */
        LOAD,
        /** Brings it from the trains. */
        UNLOAD,
        /** Gives fuel to locomotives. */
        FUEL
    }

    boolean isFluid() {
        return belt == null;
    }

    boolean isInward() {
        return kind == Kind.UNLOAD;
    }
}
