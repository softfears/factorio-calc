package com.factorioplanner.construction;

/**
 * The coordinates of one city block, counted from the crossing at its north-western corner. A block turned around has its
 * stations at the bottom, and its trains drive the other way, so they still keep to the right.
 */
record CityFrame(BuildingSite site, int left, int top, int size, boolean isTurned) {

    /** @param entity in the coordinates of the block @return the same one where it stands */
    PlacedEntity add(PlacedEntity entity) {
        PlacedEntity placed = place(entity);
        site.add(placed);
        return placed;
    }

    PlacedEntity place(PlacedEntity entity) {
        return (isTurned ? entity.turnedAround().moved(size, size) : entity).moved(left, top);
    }

    Tile place(Tile tile) {
        return isTurned ? new Tile(left + size - 1 - tile.x(), top + size - 1 - tile.y()) : new Tile(left + tile.x(), top + tile.y());
    }

    boolean isFree(Tile tile) {
        return site.isFree(place(tile));
    }
}
