package com.factorioplanner.construction;

/** Clockwise from north. The y axis points south, as in the game. */
public enum Direction {
    NORTH(0, -1), EAST(1, 0), SOUTH(0, 1), WEST(-1, 0);

    /**
     * Quarter turns that make a factory running from top to bottom run from left to right. Everything turns around the
     * corner between the tiles, so what was at the left is at the bottom afterwards.
     */
    static final int LEFT_TURN = -1;

    final int dx;
    final int dy;

    Direction(int dx, int dy) {
        this.dx = dx;
        this.dy = dy;
    }

    Direction opposite() {
        return turned(2);
    }

    Direction turned(int quarterTurns) {
        return values()[Math.floorMod(ordinal() + quarterTurns, 4)];
    }
}
