package com.factorioplanner.simulation;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Anything that takes whole tiles. Two buildings are never the same one, whatever they look like.
 *
 * @param direction quarters of a turn from north
 * @param json      the entity in the blueprint
 */
record Building(String name, int left, int top, int width, int height, int direction, JsonNode json) {

    Tile corner() {
        return new Tile(left, top);
    }

    double centerX() {
        return left + width / 2.0;
    }

    double centerY() {
        return top + height / 2.0;
    }

    /** Whether an area with these edges covers a part of it. */
    boolean isWithin(double fromX, double fromY, double toX, double toY) {
        return fromX < left + width && toX > left && fromY < top + height && toY > top;
    }

    /** {@code null} for normal quality. */
    String quality() {
        return EntityJson.quality(json);
    }

    @Override
    public boolean equals(Object other) {
        return this == other;
    }

    @Override
    public int hashCode() {
        return 31 * (31 * left + top) + name.hashCode();
    }
}
