package com.factorioplanner.construction;

/** One square of the game's grid. */
record Tile(int x, int y) {

    Tile next(Direction direction) {
        return new Tile(x + direction.dx, y + direction.dy);
    }

    /** Direction of a tile that lies in the same row or column. */
    Direction towards(Tile other) {
        if (other.y == y) {
            return other.x > x ? Direction.EAST : Direction.WEST;
        }
        return other.y > y ? Direction.SOUTH : Direction.NORTH;
    }
}
