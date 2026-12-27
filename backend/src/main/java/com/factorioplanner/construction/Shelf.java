package com.factorioplanner.construction;

import java.util.List;

/**
 * A row of equal machines in a block.
 *
 * @param top   first row of tiles of the machines
 * @param share part of the full speed of the machines that their inserters can keep up with
 */
record Shelf(RowTask task, int quarterTurns, int top, double share, List<Stand> stands) {

    /** @param arms inserters of one machine; their offsets count from its left edge */
    record Stand(int column, List<BlockDesign.Arm> arms) {
    }
}
