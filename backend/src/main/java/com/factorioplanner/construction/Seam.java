package com.factorioplanner.construction;

/**
 * A line of tiles from edge to edge of a grid that is to go, so that everything beyond it moves one tile closer.
 *
 * @param isUpright whether it runs from north to south and makes the factory narrower
 * @param tiles     row of the tile to take out by column, or column by row
 * @param cost      how much is likely to be in the way
 */
record Seam(boolean isUpright, int[] tiles, double cost) {

    boolean removes(int x, int y) {
        return isUpright ? tiles[y] == x : tiles[x] == y;
    }

    /** Where a tile that stays comes to lie. */
    Tile move(int x, int y) {
        return isUpright ? new Tile(tiles[y] < x ? x - 1 : x, y) : new Tile(x, tiles[x] < y ? y - 1 : y);
    }
}
