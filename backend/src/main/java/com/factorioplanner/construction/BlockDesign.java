package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.List;

/**
 * Cross-section of a compact block: one row of machines, or two that share the belts between them.
 *
 * @param rows   the rows of machines from north to south
 * @param lines  belts along the block
 * @param fluids pipes along the block; only blocks with one row have them
 * @param share  part of the full speed of the machines that their inserters and belts can keep up with
 */
record BlockDesign(RowTask task, int quarterTurns, List<Row> rows, List<Line> lines, List<Pipe> fluids, double share) {

    /** @param top first row of tiles of the machines */
    record Row(int top, List<Arm> arms) {
    }

    /** @param inserter offset counts from the left edge of the machine */
    record Arm(RowInserter inserter, int row) {

        /** Row of the belt or machine at the other end from the machine it belongs to. */
        int reachedRow() {
            return row + inserter.side().outwards.dy * inserter.inserter().reach();
        }
    }

    /**
     * @param lanes  lanes of an output belt that inserters fill, seen by a belt that moves east
     * @param served rows of machines that use the belt
     */
    record Line(int row, List<String> items, boolean isOutput, Belt belt, List<Integer> lanes, int served) {

        boolean isShared() {
            return items.size() > 1;
        }

        /** Most of one item that the belt can carry. */
        double itemLimit() {
            return belt.itemsPerSecond() / (isShared() || isOutput && lanes.size() == 1 ? 2 : 1);
        }
    }

    /**
     * @param exitRow  where the underground pipe from the machine comes up
     * @param trunkRow where the pipe along the block lies; equal to {@code startRow} when it touches the machines
     */
    record Pipe(RowFluid fluid, int startRow, int exitRow, int trunkRow) {

        boolean touchesMachines() {
            return startRow == trunkRow;
        }
    }

    int height() {
        int bottom = rows.getLast().top() + task.height() - 1;
        for (Line line : lines) {
            bottom = Math.max(bottom, line.row());
        }
        for (Pipe pipe : fluids) {
            bottom = Math.max(bottom, pipe.trunkRow());
        }
        return bottom + 1;
    }

    /** Tiles needed for each machine, to compare designs. */
    double tilesPerMachine() {
        return (double) (height() + 1) * task.width() / rows.size();
    }

    /** Machines in one row that the belts can serve; 0 when they are too slow even for one. */
    int longestRow() {
        double longest = Integer.MAX_VALUE;
        for (Line line : lines) {
            for (String item : line.items()) {
                double rate = task.plannedRate(item, line.isOutput()) * line.served();
                if (rate > 0) {
                    longest = Math.min(longest, Math.floor(line.itemLimit() * TrackPlanner.USABLE_SHARE / rate + 1e-9));
                }
            }
        }
        return (int) longest;
    }
}
