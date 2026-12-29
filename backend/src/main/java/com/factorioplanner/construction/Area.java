package com.factorioplanner.construction;

import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** A rectangle of tiles. */
public record Area(int x, int y, int width, int height) {

    /** Around all buildings; empty at the origin when there are none. */
    static Area around(List<PlacedEntity> entities) {
        if (entities.isEmpty()) {
            return new Area(0, 0, 0, 0);
        }
        int left = entities.stream().mapToInt(PlacedEntity::left).min().getAsInt();
        int top = entities.stream().mapToInt(PlacedEntity::top).min().getAsInt();
        return new Area(left, top, entities.stream().mapToInt(e -> e.left() + e.width()).max().getAsInt() - left,
                entities.stream().mapToInt(e -> e.top() + e.height()).max().getAsInt() - top);
    }

    /** The smallest one that holds both. */
    Area with(Area other) {
        int left = Math.min(x, other.x);
        int top = Math.min(y, other.y);
        return new Area(left, top, Math.max(right(), other.right()) - left, Math.max(bottom(), other.bottom()) - top);
    }

    /** First column to the east of it. */
    int right() {
        return x + width;
    }

    /** First row to the south of it. */
    int bottom() {
        return y + height;
    }

    boolean contains(Tile tile) {
        return tile.x() >= x && tile.x() < right() && tile.y() >= y && tile.y() < bottom();
    }

    Stream<Tile> tiles() {
        return IntStream.range(y, bottom()).boxed().flatMap(row -> IntStream.range(x, right()).mapToObj(column -> new Tile(column, row)));
    }

    /** Whether they overlap or lie next to each other without a free tile between them. */
    boolean isWithinOneTileOf(Area other) {
        return x <= other.right() && other.x <= right() && y <= other.bottom() && other.y <= bottom();
    }

    Area at(int newX, int newY) {
        return new Area(newX, newY, width, height);
    }

    Area moved(int byX, int byY) {
        return at(x + byX, y + byY);
    }

    /** See {@link Direction#LEFT_TURN}. */
    Area turned() {
        return new Area(y, -x - width, height, width);
    }

    Area mirrored() {
        return at(-x - width, y);
    }
}
