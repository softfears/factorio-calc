package com.factorioplanner.construction;

import com.factorioplanner.construction.PlacedEntity.Details;

/**
 * One side of a defence ring, seen by someone who stands inside and looks out. Positions are tiles along the side,
 * clockwise from its corner, and tiles inwards from the outer edge.
 *
 * @param outer everything within the ring, the ring included
 */
record RingSide(Area outer, Direction outward) {

    int length() {
        return outward.dx == 0 ? outer.width() : outer.height();
    }

    /** Clockwise around the factory. */
    Direction forward() {
        return outward.turned(1);
    }

    Direction inward() {
        return outward.opposite();
    }

    Tile tile(int along, int depth) {
        return switch (outward) {
            case NORTH -> new Tile(outer.x() + along, outer.y() + depth);
            case EAST -> new Tile(outer.right() - 1 - depth, outer.y() + along);
            case SOUTH -> new Tile(outer.right() - 1 - along, outer.bottom() - 1 - depth);
            case WEST -> new Tile(outer.x() + depth, outer.bottom() - 1 - along);
        };
    }

    int along(Tile tile) {
        return switch (outward) {
            case NORTH -> tile.x() - outer.x();
            case EAST -> tile.y() - outer.y();
            case SOUTH -> outer.right() - 1 - tile.x();
            case WEST -> outer.bottom() - 1 - tile.y();
        };
    }

    int depth(Tile tile) {
        return switch (outward) {
            case NORTH -> tile.y() - outer.y();
            case EAST -> outer.right() - 1 - tile.x();
            case SOUTH -> outer.bottom() - 1 - tile.y();
            case WEST -> tile.x() - outer.x();
        };
    }

    /** @param along first tile that it takes; {@code width} is measured along the side and {@code height} inwards */
    PlacedEntity building(String name, int along, int depth, int width, int height, Direction direction, Details details) {
        Tile a = tile(along, depth);
        Tile b = tile(along + width - 1, depth + height - 1);
        return new PlacedEntity(name, Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.abs(a.x() - b.x()) + 1, Math.abs(a.y() - b.y()) + 1,
                direction, details);
    }
}
