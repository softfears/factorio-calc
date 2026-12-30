package com.factorioplanner.simulation;

/** A tile of the map. Directions are counted in quarters of a turn from north. */
record Tile(int x, int y) {

    static final int NORTH = 0;
    static final int EAST = 1;
    static final int SOUTH = 2;
    static final int WEST = 3;

    private static final int[] DX = {0, 1, 0, -1};
    private static final int[] DY = {-1, 0, 1, 0};

    Tile next(int direction) {
        return new Tile(x + DX[direction], y + DY[direction]);
    }

    static int opposite(int direction) {
        return (direction + 2) % 4;
    }

    @Override
    public String toString() {
        return x + "," + y;
    }
}
