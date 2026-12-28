package com.factorioplanner.construction;

import com.factorioplanner.logistics.Belt;

import java.util.TreeMap;
import java.util.TreeSet;

/** One belt of the main bus. It runs south and dives wherever something else needs its tiles. */
final class BusLane {

    private enum Mark {
        /** A splitter stands here. */
        SPLITTER,
        /** The belt is below the ground. */
        HIDDEN,
        /** An ordinary piece of belt has to lie here: an end or a turn. */
        PLAIN
    }

    final Belt belt;
    final int x;
    int start;
    /** Last row; far away until it is known. */
    int end = Integer.MAX_VALUE;
    /** Direction of the last piece. */
    Direction leaving = Direction.SOUTH;
    private final TreeMap<Integer, Mark> marks = new TreeMap<>();

    BusLane(Belt belt, int x, int start) {
        this.belt = belt;
        this.x = x;
        this.start = start;
        marks.put(start, Mark.PLAIN);
    }

    boolean isVisible(int row) {
        return row >= start && row <= end && marks.get(row) != Mark.HIDDEN;
    }

    private boolean isHidden(int row) {
        return marks.get(row) == Mark.HIDDEN;
    }

    /** Whether the belt lies flat here, with nothing on it yet. */
    boolean isOrdinary(int row) {
        return row > start && row <= end && marks.get(row) == null && !isHidden(row - 1) && !isHidden(row + 1);
    }

    /** @return first row below everything that puts items on the belt or takes them away */
    int freeRow() {
        return marks.descendingMap().entrySet().stream().filter(e -> e.getValue() != Mark.HIDDEN).findFirst().map(e -> e.getKey() + 1).orElse(start + 1);
    }

    /** Whether the belt can end here. Where it only makes way for others further on, it is not missed. */
    boolean canEnd(int row) {
        return marks.tailMap(row, false).values().stream().allMatch(m -> m == Mark.HIDDEN);
    }

    void split(int row) {
        marks.put(row, Mark.SPLITTER);
    }

    /** Lets the belt begin farther north, as {@code piece} does. */
    void startWith(BusLane piece) {
        start = piece.start;
        marks.putAll(piece.marks);
    }

    /** Another belt puts items on it from the side here. */
    void enter(int row) {
        marks.put(row, Mark.PLAIN);
    }

    void end(int row, Direction leaving) {
        this.end = row;
        this.leaving = leaving;
        marks.tailMap(row, false).clear();
        marks.putIfAbsent(row, Mark.PLAIN);
    }

    /** @return the rows that have to go below the ground to free these ones; {@code null} when that is impossible */
    private TreeSet<Integer> hidden(int first, int last) {
        TreeSet<Integer> rows = new TreeSet<>();
        for (int row = first; row <= last; row++) {
            if (marks.get(row) != null && !isHidden(row)) {
                return null;
            }
            rows.add(row);
        }
        int from = first;
        int to = last;
        // One visible tile between two dives cannot be both an exit and an entrance.
        while (isHidden(from - 1) || isHidden(from - 2) && marks.get(from - 1) == null) {
            rows.add(--from);
        }
        while (isHidden(to + 1) || isHidden(to + 2) && marks.get(to + 1) == null) {
            rows.add(++to);
        }
        boolean isPossible = from - 1 >= start && to + 1 <= end && marks.get(from - 1) == null && marks.get(to + 1) == null
                && to - from + 2 <= belt.undergroundDistance();
        return isPossible ? rows : null;
    }

    boolean canHide(int first, int last) {
        return hidden(first, last) != null;
    }

    void hide(int first, int last) {
        hidden(first, last).forEach(r -> marks.put(r, Mark.HIDDEN));
    }

    /** Splitters are already there. */
    void build(BuildingSite site) {
        for (int row = start; row <= end; row++) {
            if (isHidden(row + 1)) {
                int entrance = row;
                while (isHidden(row + 1)) {
                    row++;
                }
                row++;
                site.undergroundBelt(belt, new Tile(x, entrance), new Tile(x, row));
            } else if (marks.get(row) != Mark.SPLITTER) {
                site.beltTile(belt, new Tile(x, row), row == end ? leaving : Direction.SOUTH);
            }
        }
    }
}
