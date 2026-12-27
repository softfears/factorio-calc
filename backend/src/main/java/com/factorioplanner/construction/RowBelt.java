package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.ArrayList;
import java.util.List;

/**
 * A belt along a row of machines. It carries one item, or two ingredients on separate lanes.
 *
 * @param far     second belt from the machines, served by long-handed inserters
 * @param row     its row of tiles, counted from the top of the machines
 * @param entries row at which every item enters or leaves the block, in the order of the items
 */
record RowBelt(RowSide side, boolean far, boolean isOutput, Belt belt, List<String> items, int row, List<Integer> entries) {

    /** Free rows that vertical belts need between two horizontal ones to dive under both. */
    static final int ENTRY_SPACING = 3;

    /** @param inner the belt between this one and the machines, or {@code null} */
    static RowBelt create(RowSide side, RowBelt inner, boolean isOutput, Belt belt, List<String> items, int machineHeight) {
        int out = side.outwards.dy;
        int row = side.row(inner == null ? 2 : 3, machineHeight);
        List<Integer> entries = new ArrayList<>();
        if (items.size() == 1) {
            entries.add(inner == null ? row : inner.outermostEntry() + ENTRY_SPACING * out);
        } else {
            int first = inner == null ? row - out : inner.outermostEntry() + ENTRY_SPACING * out;
            entries.add(first);
            entries.add(first + ENTRY_SPACING * out);
        }
        return new RowBelt(side, inner != null, isOutput, belt, List.copyOf(items), row, List.copyOf(entries));
    }

    /** Row in which the belt continues after its items have met. */
    int junction() {
        return items.size() == 1 ? entries.getFirst() : entries.getFirst() + side.outwards.dy;
    }

    /** Most of one item that the belt can carry: inserters fill one lane, and two items have a lane each. */
    double itemLimit() {
        return belt.itemsPerSecond() / (isOutput || items.size() > 1 ? 2 : 1);
    }

    private int outermostEntry() {
        return entries.getLast();
    }
}
