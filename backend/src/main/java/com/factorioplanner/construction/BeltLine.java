package com.factorioplanner.construction;

import com.factorioplanner.construction.Block.Lane;
import com.factorioplanner.power.NuclearRecycling;

import java.util.ArrayList;
import java.util.List;

/** One belt full of an item between blocks: where it comes from and which blocks take from it. */
final class BeltLine {

    /** An end of a belt along a block. A belt shared by two items has one for each. */
    record Pin(Lane lane, String item) {

        boolean isRecoveredUranium() {
            return item.equals(NuclearRecycling.RECOVERED)
                    && lane.task.process().id().equals(NuclearRecycling.REPROCESS);
        }

        double rate() {
            return lane.plannedRate(item);
        }
    }

    final ItemNet net;
    final List<Pin> sources = new ArrayList<>();
    final List<Pin> users = new ArrayList<>();
    final double[] lanes = new double[2];
    /** Comes from the northern edge of the blueprint. */
    boolean isSupplied;
    /** Leaves at the southern edge. */
    boolean isDelivered;
    /** Takes what its own users leave; {@code null} without one. */
    BeltLine overflow;
    double supply;
    double demand;

    BeltLine(ItemNet net) {
        this.net = net;
    }
}
